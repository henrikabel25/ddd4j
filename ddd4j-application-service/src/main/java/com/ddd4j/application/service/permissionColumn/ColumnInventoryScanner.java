package com.ddd4j.application.service.permissionColumn;

import com.ddd4j.infrastructure.cache.util.ReactiveRedisCacheHelper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.AutoConfigurationPackages;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ApplicationContext;
import org.springframework.context.MessageSource;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.context.event.EventListener;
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
import java.util.Locale;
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
            Map.entry(dto("gen", "GenTemplateCommand"), Set.of("gen:template")));

    private static final String DATA_CLASS_PACKAGE_MARK = ".dto.";
    private static final String WEB_PACKAGE_SUFFIX = ".web";
    private static final String APPLICATION_SERVICE_PREFIX = "application.service.";

    private static final String FALLBACK_SCAN_ROOT = resolveFallbackScanRoot();
    private static final String REQUEST_MAPPING_ANNOTATION = "org.springframework.web.bind.annotation.RequestMapping";
    private static final Set<String> REQUIRED_ANNOTATIONS = Set.of("NotNull", "NotBlank", "NotEmpty");
    private static final Duration BASELINE_TTL = Duration.ofDays(3650);

    private final ScanBaseline scanBaseline;

    private final ReactiveRedisCacheHelper reactiveRedisCacheHelper;

    private final AtomicBoolean refreshing = new AtomicBoolean(false);

    @Autowired(required = false)
    private MessageSource messageSource;

    @Autowired(required = false)
    private ApplicationContext applicationContext;

    private volatile Set<String> cachedRoots;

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
            Map<String, Set<String>> pagesByClass = findPageBindings(types);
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
            ScanBaseline.ScanResult previous = scanBaseline.current();
            if (result.isEmpty() && !previous.isEmpty()) {
                log.warn(message("log.permissionColumn.scan.emptyGuard",
                        previous.classesByName().size(), String.join(", ", scanRoots())));
                return previous;
            }
            scanBaseline.publish(result);
            pushToCache(result);
            log.info(message("log.permissionColumn.scan.completed", classes.size(), result.viewCount(),
                    result.commandCount(), classesByPage.size(), costMillis,
                    String.join(", ", scanRoots())));
            return result;
        } catch (Throwable e) {
            log.warn(message("log.permissionColumn.scan.failed", e.toString()));
            return scanBaseline.current();
        }
    }

    public ScanBaseline.ScanResult refresh() {
        return scan();
    }

    public Mono<ScanBaseline.ScanResult> refreshExclusive() {
        return Mono.defer(() -> {
            if (!refreshing.compareAndSet(false, true)) {
                log.info(message("log.permissionColumn.scan.busy"));
                return Mono.just(scanBaseline.current());
            }
            return Mono.fromCallable(this::scan)
                    .subscribeOn(reactor.core.scheduler.Schedulers.boundedElastic())
                    .doOnSuccess(result -> refreshing.set(false))
                    .doOnError(e -> refreshing.set(false))
                    .doFinally(signal -> refreshing.set(false));
        });
    }

    private ScannedClass scanClass(Class<?> type, Set<String> pagePaths) {
        List<String> fieldNames = fieldNamesOf(type);
        Set<String> fields = new LinkedHashSet<>(fieldNames);
        Set<String> required = annotatedRequiredOf(type);
        for (String group : CLASS_GROUPS.getOrDefault(tailOf(type.getName()), Set.of())) {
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
        Map<String, Class<?>> types = new LinkedHashMap<>();
        for (String root : scanRoots()) {
            provider.findCandidateComponents(root).forEach(definition -> {
                Class<?> type = load(definition.getBeanClassName());
                if (type != null && !type.isEnum() && !type.isInterface()) {
                    types.putIfAbsent(type.getName(), type);
                }
            });
        }
        List<Class<?>> result = new ArrayList<>(types.values());
        result.sort((a, b) -> a.getName().compareTo(b.getName()));
        return result;
    }

    private boolean isDataClassName(String className) {
        if (className == null || className.indexOf('$') >= 0 || tailOf(className) == null) {
            return false;
        }
        if (!className.contains(DATA_CLASS_PACKAGE_MARK)) {
            return false;
        }
        return className.endsWith("View") || className.endsWith("Command");
    }

    private Map<String, Set<String>> findPageBindings(List<Class<?>> dataClasses) {
        Map<String, Class<?>> dataClassByName = new LinkedHashMap<>();
        dataClasses.forEach(type -> dataClassByName.put(type.getName(), type));
        Map<String, Set<String>> pagesByClass = new LinkedHashMap<>();
        for (Class<?> controller : findControllers()) {
            String pagePath = requestPathOf(controller);
            if (pagePath == null) {
                log.warn(message("log.permissionColumn.page.noRequestMapping", controller.getName()));
                continue;
            }
            Set<Class<?>> bound = new LinkedHashSet<>();
            collectControllerSignatures(controller, bound);
            for (Field field : controller.getDeclaredFields()) {
                Class<?> service = field.getType();
                if (isDataClass(service)) {
                    bound.add(service);
                    continue;
                }
                if (!service.getSimpleName().endsWith("QueryService")
                        && !service.getSimpleName().endsWith("ApplicationService")
                        && !service.getSimpleName().endsWith("CommandService")) {
                    continue;
                }
                Set<Class<?>> serviceTypes = new LinkedHashSet<>();
                collectServiceSignatures(service, serviceTypes);
                if (serviceTypes.stream().noneMatch(type -> type.getSimpleName().endsWith("View"))) {
                    // Generated QueryServices reference the View only inside method bodies;
                    // fall back to the <Owner>QueryService -> <Owner>View naming convention.
                    Class<?> conventionalView = conventionalViewOf(service, dataClassByName);
                    if (conventionalView != null) {
                        serviceTypes.add(conventionalView);
                    }
                }
                bound.addAll(serviceTypes);
            }
            for (Class<?> type : bound) {
                if (isDataClass(type)) {
                    pagesByClass.computeIfAbsent(type.getName(), k -> new TreeSet<>()).add(pagePath);
                }
            }
        }
        return pagesByClass;
    }

    private Class<?> conventionalViewOf(Class<?> service, Map<String, Class<?>> dataClasses) {
        String simpleName = service.getSimpleName();
        if (!simpleName.endsWith("QueryService")) {
            return null;
        }
        String owner = simpleName.substring(0, simpleName.length() - "QueryService".length());
        Package servicePackage = service.getPackage();
        if (owner.isEmpty() || servicePackage == null) {
            return null;
        }
        Class<?> samePackage = dataClasses.get(servicePackage.getName() + ".dto." + owner + "View");
        if (samePackage != null) {
            return samePackage;
        }
        Class<?> foreign = null;
        for (Class<?> candidate : dataClasses.values()) {
            if (!candidate.getSimpleName().equals(owner + "View")) {
                continue;
            }
            if (candidate.getPackageName().startsWith(servicePackage.getName() + ".")) {
                return candidate;
            }
            if (foreign == null) {
                foreign = candidate;
            } else {
                return null;
            }
        }
        return foreign;
    }

    private List<Class<?>> findControllers() {
        Map<String, Class<?>> controllers = new LinkedHashMap<>();
        for (String root : scanRoots()) {
            String webPackage = root + WEB_PACKAGE_SUFFIX;
            ClassPathScanningCandidateComponentProvider provider = new ClassPathScanningCandidateComponentProvider(false);
            provider.addIncludeFilter((reader, factory) -> {
                String name = reader.getClassMetadata().getClassName();
                return name.startsWith(webPackage + ".") && name.endsWith("Controller") && name.indexOf('$') < 0;
            });
            provider.findCandidateComponents(webPackage).forEach(definition -> {
                Class<?> type = load(definition.getBeanClassName());
                if (type != null) {
                    controllers.putIfAbsent(type.getName(), type);
                }
            });
        }
        List<Class<?>> result = new ArrayList<>(controllers.values());
        result.sort((a, b) -> a.getName().compareTo(b.getName()));
        return result;
    }

    private void collectControllerSignatures(Class<?> controller, Set<Class<?>> out) {
        for (Method method : controller.getDeclaredMethods()) {
            for (Type parameterType : method.getGenericParameterTypes()) {
                collectDataTypes(parameterType, out, 0);
            }
            collectDataTypes(method.getGenericReturnType(), out, 0);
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

    private String requestPathOf(Class<?> controller) {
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
                log.warn(message("log.permissionColumn.page.readRequestMappingFailed", controller.getName(),
                        e.getMessage()));
            }
        }
        return null;
    }

    private boolean isDataClass(Class<?> type) {
        return type != null && isDataClassName(type.getName());
    }

    private static String resolveFallbackScanRoot() {
        String pkg = ColumnInventoryScanner.class.getPackageName();
        int marker = pkg.lastIndexOf("." + APPLICATION_SERVICE_PREFIX);
        return marker > 0 ? pkg.substring(0, marker) : pkg;
    }

    private Set<String> scanRoots() {
        Set<String> roots = cachedRoots;
        if (roots == null) {
            roots = resolveScanRoots();
            cachedRoots = roots;
        }
        return roots;
    }

    private Set<String> resolveScanRoots() {
        if (applicationContext != null) {
            try {
                List<String> packages = AutoConfigurationPackages.get(applicationContext);
                if (!packages.isEmpty()) {
                    return Collections.unmodifiableSet(new LinkedHashSet<>(packages));
                }
            } catch (IllegalStateException e) {
                log.warn(message("log.permissionColumn.scan.rootFallback", e.getMessage(), FALLBACK_SCAN_ROOT));
            }
        }
        return Set.of(FALLBACK_SCAN_ROOT);
    }

    private String tailOf(String className) {
        if (className == null) {
            return null;
        }
        String tail = null;
        for (String root : scanRoots()) {
            String prefix = root + ".";
            if (className.startsWith(prefix)) {
                String candidate = className.substring(prefix.length());
                if (tail == null || candidate.length() < tail.length()) {
                    tail = candidate;
                }
            }
        }
        return tail;
    }

    private String message(String key, Object... args) {
        if (messageSource == null) {
            return key;
        }
        return messageSource.getMessage(key, args, (Locale) null);
    }

    private void pushToCache(ScanBaseline.ScanResult result) {
        try {
            reactiveRedisCacheHelper.setCache(ScanBaseline.BASELINE_CACHE_KEY, result, BASELINE_TTL)
                    .subscribe(saved -> {
                    }, e -> log.warn(message("log.permissionColumn.redis.writeFailed", e.getMessage())));
        } catch (RuntimeException e) {
            log.warn(message("log.permissionColumn.redis.writeError", e.getMessage()));
        }
    }

    public void restoreFromCache() {
        if (!scanBaseline.current().isEmpty()) {
            return;
        }
        try {
            reactiveRedisCacheHelper.getCache(ScanBaseline.BASELINE_CACHE_KEY, ScanBaseline.ScanResult.class)
                    .subscribe(scanBaseline::publish,
                            e -> log.warn(message("log.permissionColumn.redis.readFailed", e.getMessage())));
        } catch (RuntimeException e) {
            log.warn(message("log.permissionColumn.redis.readError", e.getMessage()));
        }
    }

    private ClassPathScanningCandidateComponentProvider provider() {
        ClassPathScanningCandidateComponentProvider provider = new ClassPathScanningCandidateComponentProvider(false);
        provider.addIncludeFilter((reader, factory) ->
                isDataClassName(reader.getClassMetadata().getClassName()));
        return provider;
    }

    private Class<?> load(String className) {
        try {
            return Class.forName(className, false, ColumnInventoryScanner.class.getClassLoader());
        } catch (Throwable e) {
            log.warn(message("log.permissionColumn.class.loadFailed", className, e.toString()));
            return null;
        }
    }

    private static Map<String, Set<String>> castPages(Map<String, TreeSet<String>> classesByPage) {
        Map<String, Set<String>> result = new LinkedHashMap<>();
        classesByPage.forEach((page, names) -> result.put(page, new LinkedHashSet<>(names)));
        return result;
    }

    private static String dto(String module, String simpleName) {
        return APPLICATION_SERVICE_PREFIX + module + ".dto." + simpleName;
    }
}
