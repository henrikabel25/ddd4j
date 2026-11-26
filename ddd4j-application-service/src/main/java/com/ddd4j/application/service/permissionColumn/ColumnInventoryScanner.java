package com.ddd4j.application.service.permissionColumn;

import com.ddd4j.infrastructure.cache.util.ReactiveRedisCacheHelper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.context.event.EventListener;
import org.springframework.core.type.filter.TypeFilter;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

import java.lang.annotation.Annotation;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.RecordComponent;
import java.lang.reflect.Type;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.atomic.AtomicBoolean;

@Slf4j
@Component
@RequiredArgsConstructor
public class ColumnInventoryScanner {

    public static final Set<String> STRUCT_FIELDS = Set.of(
            "id", "parentId", "children", "hasChildren", "version", "deleteStatus");

    private static final Map<String, Set<String>> BUILTIN_REQUIRED_FIELDS = Map.of(
            "sys:user", Set.of("username", "password", "deptId"),
            // RoleBasicInfo(roleName, roleCode) + RoleExtendInfo(roleStatus)
            "sys:role", Set.of("roleName", "roleCode", "roleStatus"),
            "sys:dept", Set.of("deptName"),
            // PostBasicInfo(postCode, postName) + PostExtendInfo(sortOrder, postStatus)
            "sys:post", Set.of("postCode", "postName", "sortOrder", "postStatus"),
            "sys:menu", Set.of("menuType", "permission"),
            "sys:dict", Set.of("dictName", "dictCode", "sortOrder", "dictStatus",
                    "itemLabel", "itemValue", "itemStatus"));

    private static final Map<String, Set<String>> CLASS_GROUPS = Map.ofEntries(
            Map.entry(dto("user", "SysUserView"), Set.of("sys:user")),
            Map.entry(dto("user", "SysUserCommand"), Set.of("sys:user")),
            Map.entry(dto("user", "SysUserPostView"), Set.of("sys:userPost")),
            Map.entry(dto("user", "SysUserPostCommand"), Set.of("sys:userPost")),
            Map.entry(dto("user", "SysUserRoleView"), Set.of("sys:userPost")),
            Map.entry(dto("user", "SysUserRoleCommand"), Set.of("sys:userPost")),
            Map.entry(dto("role", "SysRoleView"), Set.of("sys:role")),
            Map.entry(dto("role", "SysRoleCommand"), Set.of("sys:role")),
            Map.entry(dto("dept", "SysDeptView"), Set.of("sys:dept")),
            Map.entry(dto("dept", "SysDeptCommand"), Set.of("sys:dept")),
            Map.entry(dto("post", "SysPostView"), Set.of("sys:post")),
            Map.entry(dto("post", "SysPostCommand"), Set.of("sys:post")),
            Map.entry(dto("menu", "SysMenuView"), Set.of("sys:menu")),
            Map.entry(dto("menu", "SysMenuCommand"), Set.of("sys:menu")),
            Map.entry(dto("dict", "SysDictView"), Set.of("sys:dict")),
            Map.entry(dto("dict", "SysDictCommand"), Set.of("sys:dict")),
            Map.entry(dto("dict", "SysDictItemView"), Set.of("sys:dict")),
            Map.entry(dto("dict", "SysDictItemCommand"), Set.of("sys:dict")),
            Map.entry(dto("gen", "GenTableInfoView"), Set.of("gen:table")),
            Map.entry(dto("gen", "GenColumnsView"), Set.of("gen:columns")),
            Map.entry(dto("gen", "GenColumnsCommand"), Set.of("gen:columns")),
            Map.entry(dto("gen", "GenAggregateView"), Set.of("gen:aggregate")),
            Map.entry(dto("gen", "GenAggregateCommand"), Set.of("gen:aggregate")),
            Map.entry(dto("gen", "GenProjectInfoView"), Set.of("gen:projectInfo")),
            Map.entry(dto("gen", "GenProjectInfoCommand"), Set.of("gen:projectInfo")),
            Map.entry(dto("gen", "GenColumnBindView"), Set.of("gen:column")),
            Map.entry(dto("gen", "GenColumnBindCommand"), Set.of("gen:column")),
            Map.entry(dto("gen", "GenTemplateView"), Set.of("gen:template")),
            Map.entry(dto("gen", "GenTemplateCommand"), Set.of("gen:template")),
            Map.entry(dto("testUser", "TestUserView"), Set.of("testUser:testUser")),
            Map.entry(dto("testUser", "TestUserCommand"), Set.of("testUser:testUser")));

    private static final String DATA_CLASS_PACKAGE_MARK = ".dto.";
    private static final String WEB_PACKAGE = "com.ddd4j.web";
    private static final String REQUEST_MAPPING_ANNOTATION = "org.springframework.web.bind.annotation.RequestMapping";
    private static final Set<String> REQUIRED_ANNOTATIONS = Set.of("NotNull", "NotBlank", "NotEmpty");
    private static final Duration BASELINE_TTL = Duration.ofDays(3650);

    private final ScanBaseline scanBaseline;

    private final ReactiveRedisCacheHelper reactiveRedisCacheHelper;

    private final AtomicBoolean refreshing = new AtomicBoolean(false);

    public static Set<String> builtinRequired(String group) {
        if (group == null) {
            return Set.of();
        }
        Set<String> fields = BUILTIN_REQUIRED_FIELDS.get(group.trim());
        return fields == null ? Set.of() : fields;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void scanAfterStartup() {
        reactor.core.scheduler.Schedulers.boundedElastic().schedule(() -> {
            restoreFromCache();
            scan();
        });
    }

    public ScanBaseline.ScanResult scan() {
        long startedAt = System.currentTimeMillis();
        long beganNanos = System.nanoTime();
        try {
            List<Class<?>> types = findDataClasses();
            Map<String, Set<String>> pagesByClass = findPageBindings();
            Map<String, ScannedClass> classes = new LinkedHashMap<>();
            for (Class<?> type : types) {
                ScannedClass scanned = scanClass(type, pagesByClass.getOrDefault(type.getName(), Set.of()));
                classes.put(scanned.className(), scanned);
            }
            Map<String, Set<String>> classesByPage = new TreeMap<>();
            pagesByClass.forEach((className, paths) -> paths.forEach(
                    path -> classesByPage.computeIfAbsent(path, k -> new TreeSet<>()).add(className)));
            long costMillis = (System.nanoTime() - beganNanos) / 1_000_000L;
            ScanBaseline.ScanResult result =
                    new ScanBaseline.ScanResult(classes, classesByPage, startedAt, costMillis);
            scanBaseline.publish(result);
            pushToCache(result);
            log.info("列权限清单扫描完成：数据类 {} 个（View 类 {}、Command 类 {}），页面 {} 个，耗时 {} ms",
                    classes.size(), result.viewCount(), result.commandCount(), classesByPage.size(), costMillis);
            return result;
        } catch (Throwable e) {
            log.warn("列权限清单扫描失败，沿用上一份基线（fail-open，C-3）：cause={}", e.toString());
            return scanBaseline.current();
        }
    }

    public ScanBaseline.ScanResult refresh() {
        return scan();
    }

    public Mono<ScanBaseline.ScanResult> refreshExclusive() {
        return Mono.defer(() -> {
            if (!refreshing.compareAndSet(false, true)) {
                log.info("列权限清单已有一轮刷新在跑，本次直接复用当前基线");
                return Mono.just(scanBaseline.current());
            }
            return Mono.fromCallable(this::scan)
                    .subscribeOn(reactor.core.scheduler.Schedulers.boundedElastic())
                    .doFinally(signal -> refreshing.set(false));
        });
    }

    private ScannedClass scanClass(Class<?> type, Set<String> pagePaths) {
        List<String> fieldNames = fieldNamesOf(type);
        Set<String> fields = new LinkedHashSet<>(fieldNames);
        Set<String> required = annotatedRequiredOf(type);
        for (String group : CLASS_GROUPS.getOrDefault(type.getName(), Set.of())) {
            builtinRequired(group).stream().filter(fields::contains).forEach(required::add);
        }
        Set<String> struct = new LinkedHashSet<>();
        fieldNames.stream().filter(STRUCT_FIELDS::contains).forEach(struct::add);
        required.removeAll(struct);
        return new ScannedClass(type.getName(), sourceOf(type), fieldNames, required, struct, pagePaths);
    }

    private static ScannedClass.Source sourceOf(Class<?> type) {
        return type.getSimpleName().endsWith("Command") ? ScannedClass.Source.COMMAND : ScannedClass.Source.VIEW;
    }

    private static List<String> fieldNamesOf(Class<?> type) {
        List<String> names = new ArrayList<>();
        if (type.isRecord()) {
            Arrays.stream(type.getRecordComponents()).map(RecordComponent::getName).forEach(names::add);
            return names;
        }
        Set<String> seen = new LinkedHashSet<>();
        for (Class<?> current = type; current != null && current != Object.class; current = current.getSuperclass()) {
            for (Field field : current.getDeclaredFields()) {
                if (field.isSynthetic() || Modifier.isStatic(field.getModifiers())
                        || Modifier.isTransient(field.getModifiers())) {
                    continue;
                }
                seen.add(field.getName());
            }
        }
        names.addAll(seen);
        return names;
    }

    private static Set<String> annotatedRequiredOf(Class<?> type) {
        Set<String> required = new LinkedHashSet<>();
        if (type.isRecord()) {
            for (RecordComponent component : type.getRecordComponents()) {
                if (hasRequiredAnnotation(Arrays.asList(component.getAnnotations()))) {
                    required.add(component.getName());
                }
            }
            return required;
        }
        for (Class<?> current = type; current != null && current != Object.class; current = current.getSuperclass()) {
            for (Field field : current.getDeclaredFields()) {
                if (!field.isSynthetic() && hasRequiredAnnotation(Arrays.asList(field.getAnnotations()))) {
                    required.add(field.getName());
                }
            }
        }
        return required;
    }

    private static boolean hasRequiredAnnotation(List<Annotation> annotations) {
        return annotations.stream()
                .anyMatch(annotation -> REQUIRED_ANNOTATIONS.contains(annotation.annotationType().getSimpleName()));
    }

    private List<Class<?>> findDataClasses() {
        ClassPathScanningCandidateComponentProvider provider = provider();
        List<Class<?>> types = new ArrayList<>();
        provider.findCandidateComponents("com.ddd4j").forEach(definition -> {
            Class<?> type = load(definition.getBeanClassName());
            if (type != null && !type.isEnum() && !type.isInterface()) {
                types.add(type);
            }
        });
        types.sort((a, b) -> a.getName().compareTo(b.getName()));
        return types;
    }

    private static final TypeFilter DATA_CLASS_FILTER = (reader, factory) ->
            isDataClassName(reader.getClassMetadata().getClassName());

    static boolean isDataClassName(String className) {
        if (className == null || className.indexOf('$') >= 0 || !className.startsWith("com.ddd4j.")) {
            return false;
        }
        if (!className.contains(DATA_CLASS_PACKAGE_MARK)) {
            return false;
        }
        return className.endsWith("View") || className.endsWith("Command");
    }

    private Map<String, Set<String>> findPageBindings() {
        Map<String, Set<String>> pagesByClass = new LinkedHashMap<>();
        for (Class<?> controller : findControllers()) {
            String pagePath = requestPathOf(controller);
            if (pagePath == null) {
                log.warn("控制器 {} 上没有读到 @RequestMapping 路径，跳过页面绑定", controller.getName());
                continue;
            }
            Set<Class<?>> bound = new LinkedHashSet<>();
            collectParameterTypes(controller, bound);
            for (Field field : controller.getDeclaredFields()) {
                Class<?> service = field.getType();
                if (isDataClass(service)) {
                    bound.add(service);
                    continue;
                }
                if (!service.getSimpleName().endsWith("QueryService")
                        && !service.getSimpleName().endsWith("CommandService")) {
                    continue;
                }
                collectServiceSignatures(service, bound);
            }
            for (Class<?> type : bound) {
                if (isDataClass(type)) {
                    pagesByClass.computeIfAbsent(type.getName(), k -> new TreeSet<>()).add(pagePath);
                }
            }
        }
        return pagesByClass;
    }

    private List<Class<?>> findControllers() {
        ClassPathScanningCandidateComponentProvider provider = new ClassPathScanningCandidateComponentProvider(false);
        provider.addIncludeFilter((reader, factory) -> {
            String name = reader.getClassMetadata().getClassName();
            return name.startsWith(WEB_PACKAGE + ".") && name.endsWith("Controller") && name.indexOf('$') < 0;
        });
        List<Class<?>> controllers = new ArrayList<>();
        provider.findCandidateComponents(WEB_PACKAGE).forEach(definition -> {
            Class<?> type = load(definition.getBeanClassName());
            if (type != null) {
                controllers.add(type);
            }
        });
        controllers.sort((a, b) -> a.getName().compareTo(b.getName()));
        return controllers;
    }

    private void collectParameterTypes(Class<?> controller, Set<Class<?>> out) {
        for (Method method : controller.getDeclaredMethods()) {
            for (Class<?> parameterType : method.getParameterTypes()) {
                if (isDataClass(parameterType)) {
                    out.add(parameterType);
                }
            }
        }
    }

    private void collectServiceSignatures(Class<?> service, Set<Class<?>> out) {
        for (Method method : service.getDeclaredMethods()) {
            for (Type parameterType : method.getGenericParameterTypes()) {
                collectDataTypes(parameterType, out, 0);
            }
            collectDataTypes(method.getGenericReturnType(), out, 0);
        }
    }

    private void collectDataTypes(Type type, Set<Class<?>> out, int depth) {
        if (depth > 4 || type == null) {
            return;
        }
        if (type instanceof Class<?> clazz) {
            if (isDataClass(clazz)) {
                out.add(clazz);
            }
            return;
        }
        if (type instanceof ParameterizedType parameterized) {
            collectDataTypes(parameterized.getRawType(), out, depth + 1);
            for (Type argument : parameterized.getActualTypeArguments()) {
                collectDataTypes(argument, out, depth + 1);
            }
        }
    }

    private static String requestPathOf(Class<?> controller) {
        for (Annotation annotation : controller.getAnnotations()) {
            if (!REQUEST_MAPPING_ANNOTATION.equals(annotation.annotationType().getName())) {
                continue;
            }
            try {
                Object value = annotation.annotationType().getMethod("value").invoke(annotation);
                if (value instanceof String[] paths && paths.length > 0 && !paths[0].isBlank()) {
                    return paths[0].trim();
                }
            } catch (ReflectiveOperationException e) {
                log.warn("读取 {} 的 @RequestMapping 失败，跳过该页绑定：cause={}", controller.getName(), e.getMessage());
            }
        }
        return null;
    }

    private static boolean isDataClass(Class<?> type) {
        return type != null && isDataClassName(type.getName());
    }

    private void pushToCache(ScanBaseline.ScanResult result) {
        try {
            reactiveRedisCacheHelper.setCache(ScanBaseline.BASELINE_CACHE_KEY, result, BASELINE_TTL)
                    .subscribe(saved -> {
                    }, e -> log.warn("列权限清单写 Redis 失败，内存快照仍然有效：cause={}", e.getMessage()));
        } catch (RuntimeException e) {
            log.warn("列权限清单写 Redis 异常，内存快照仍然有效：cause={}", e.getMessage());
        }
    }

    public void restoreFromCache() {
        if (!scanBaseline.current().isEmpty()) {
            return;
        }
        try {
            reactiveRedisCacheHelper.getCache(ScanBaseline.BASELINE_CACHE_KEY, ScanBaseline.ScanResult.class)
                    .subscribe(scanBaseline::publish,
                            e -> log.warn("列权限清单基线读取失败，等本轮重扫：cause={}", e.getMessage()));
        } catch (RuntimeException e) {
            log.warn("列权限清单基线读取异常，等本轮重扫：cause={}", e.getMessage());
        }
    }

    private ClassPathScanningCandidateComponentProvider provider() {
        ClassPathScanningCandidateComponentProvider provider = new ClassPathScanningCandidateComponentProvider(false);
        provider.addIncludeFilter(DATA_CLASS_FILTER);
        return provider;
    }

    private static Class<?> load(String className) {
        try {
            return Class.forName(className, false, ColumnInventoryScanner.class.getClassLoader());
        } catch (Throwable e) {
            log.warn("类 {} 加载失败，本轮清单不含它：cause={}", className, e.toString());
            return null;
        }
    }

    private static Map<String, Set<String>> castPages(Map<String, TreeSet<String>> classesByPage) {
        Map<String, Set<String>> result = new LinkedHashMap<>();
        classesByPage.forEach((page, names) -> result.put(page, new LinkedHashSet<>(names)));
        return result;
    }

    private static String dto(String module, String simpleName) {
        return "com.ddd4j.application.service." + module + ".dto." + simpleName;
    }
}
