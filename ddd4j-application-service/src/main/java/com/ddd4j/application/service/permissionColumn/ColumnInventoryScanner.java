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

/**
 * 数据类扫描器（本期唯一的"新能力"）：列权限的坐标从"菜单"换成"数据类 + 动作"以后，
 * <b>到底有哪些数据类、每个类有哪些字段、哪些必填/结构、哪个页面在用哪份数据</b>只能从代码里扫出来。
 * 产物被三处共用，禁止各算各的（见 {@link ScanBaseline}）。
 *
 * <h2>扫法（不引入新依赖）</h2>
 * <ul>
 *   <li><b>范围</b>：{@code com.ddd4j.**} 下类名以 {@code View} / {@code Command} 结尾、且包名含
 *       {@code .dto} 的类（实测现有命名已统一：{@code SysUserView}、{@code SysUserCommand}、
 *       {@code GenTableInfoView} 全在 {@code …service.<模块>.dto} 里）。内部类（类名带 {@code $}）不算数据类。</li>
 *   <li><b>字段集</b>：record 取 {@code getRecordComponents()}，普通类取 {@code getDeclaredFields()}
 *       去掉 {@code static}/{@code transient}/合成字段并沿父类上溯。实测 47 个 View/Command 全是
 *       Lombok {@code @Data} 单层类（无父类继承、无构造器校验），所以不需要递归展开继承链以外的猜测。</li>
 *   <li><b>必填</b>：两条静态来源——字段上的 {@code @NotNull}/{@code @NotBlank}/{@code @NotEmpty}
 *       （实测出现在 {@code SaveRoleGrantsCommand}、{@code SaveMenuRulesCommand} 上），
 *       以及内置页面常量表 {@link #BUILTIN_REQUIRED_FIELDS}（D11 第二轨，本类是唯一来源）。
 *       生成模块原先那条「查 {@code gen_columns} 拿元数据字段」的轨道随"页面 + 实体组"派生一起退场：
 *       规则改成挂在<b>数据类</b>上之后不需要按页面猜字段，扫描器也保持无库可依。</li>
 *   <li><b>页面↔数据类</b>：扫 {@code com.ddd4j.web} 的控制器，取类上 {@code @RequestMapping} 前缀为页面路径，
 *       再顺着控制器注入的 {@code *QueryService} / {@code *CommandService} 的方法签名（泛型返回类型与入参类型）
 *       收集它们产出/消费的 View / Command 类。<b>映射不到就是空集</b>，不做名字或包名推断。</li>
 * </ul>
 *
 * <h2>失败口径（C-3 fail-open）</h2>
 * 扫描整体 {@code try/catch}：任何异常只 WARN 并<b>沿用上一份基线</b>，绝不拖住启动、绝不抛给调用方。
 * 启动钩子排在 {@link ApplicationReadyEvent}，且放到 {@code boundedElastic} 上跑，不占启动线程。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ColumnInventoryScanner {

    /**
     * D6 结构字段豁免（清单唯一来源）：硬编码常量，任何页面、任何数据类都不许剔除
     * —— 剔了 {@code id} 行操作与编辑定位就失效，剔了 {@code version} 乐观锁形同放开并发覆盖，
     * 剔了 {@code parentId}/{@code children}/{@code hasChildren} 树展不开，剔了 {@code deleteStatus} 回收站失能。
     * <p>写侧守卫与配置台的置灰集都读这一个常量，不再有第二份清单。
     */
    public static final Set<String> STRUCT_FIELDS = Set.of(
            "id", "parentId", "children", "hasChildren", "version", "deleteStatus");

    /**
     * 内置页面必填常量表（D11 第二轨）：键为实体组名（权限码前两段），值为 JSON 字段名。
     * 逐项对照领域校验，只收"缺了会被领域层拒绝"的字段，不收前端约定必填
     * （口径与本表搬迁前完全一致；宁缺不滥，误置灰会让 owner 配不出规则）。
     */
    private static final Map<String, Set<String>> BUILTIN_REQUIRED_FIELDS = Map.of(
            // Account 的 Username/Password record + SysUserDomainFactoryImpl 的 deptId + updateUser 的 deptId 校验
            "sys:user", Set.of("username", "password", "deptId"),
            // RoleBasicInfo(roleName, roleCode) + RoleExtendInfo(roleStatus)
            "sys:role", Set.of("roleName", "roleCode", "roleStatus"),
            // DeptBasicInfo(deptName)；parentId 由 STRUCT_FIELDS 覆盖
            "sys:dept", Set.of("deptName"),
            // PostBasicInfo(postCode, postName) + PostExtendInfo(sortOrder, postStatus)
            "sys:post", Set.of("postCode", "postName", "sortOrder", "postStatus"),
            // MenuExtendInfo.menuType（策略 check 处 Integer 拆箱，null 直接 NPE）+ Button.permission（record 校验）
            "sys:menu", Set.of("menuType", "permission"),
            // DictBasicInfo(dictName, dictCode) + DictExtendInfo + DictItemBasicInfo + DictItemExtendInfo：
            // 字典与字典项同属 sys:dict 组，必填取两实体并集，否则字典项新增会事后失败（D11 要消灭的场景）
            "sys:dict", Set.of("dictName", "dictCode", "sortOrder", "dictStatus",
                    "itemLabel", "itemValue", "itemStatus"));

    /**
     * 数据类 → 它承载的实体组：把内置必填常量表落到具体类上的<b>显式</b>声明（精确类全名，
     * 禁止包名/后缀/前缀推断）。扫不到绑定的类（{@code GenView}、{@code ProjectTreeView} 这类
     * 聚合返回体）故意留空 = 只按注解判必填，不把"我没核对过"写成"它没有必填"。
     */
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
            // 字典与字典项两组页面共用 sys:dict（E12/C-1 实测前两段派生同组），必填是并集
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
    /**
     * 基线 JSON 的存活期。Redis helper 只提供带 TTL 的写入（禁改清单里的公共文件），
     * 这里取十年——实际语义就是"不过期、每次刷新覆盖"。
     */
    private static final Duration BASELINE_TTL = Duration.ofDays(3650);

    private final ScanBaseline scanBaseline;

    private final ReactiveRedisCacheHelper reactiveRedisCacheHelper;

    /** D24 单例加锁位：保证同一时刻只有一轮全类路径扫描在跑。 */
    private final AtomicBoolean refreshing = new AtomicBoolean(false);

    /**
     * 内置组的必填字段：扫描器自己算 requiredFields 与配置台读清单都走这一个方法，不留第二处口径。
     */
    public static Set<String> builtinRequired(String group) {
        if (group == null) {
            return Set.of();
        }
        Set<String> fields = BUILTIN_REQUIRED_FIELDS.get(group.trim());
        return fields == null ? Set.of() : fields;
    }

    /**
     * 启动后跑一轮：先从 Redis 拿上一份基线顶上（多实例/重启后立刻可用），再重扫覆盖它。
     * 放后台线程，扫描耗时不计入启动时间。
     */
    @EventListener(ApplicationReadyEvent.class)
    public void scanAfterStartup() {
        reactor.core.scheduler.Schedulers.boundedElastic().schedule(() -> {
            restoreFromCache();
            scan();
        });
    }

    /**
     * 全量重扫并对外发布。返回本轮基线；<b>失败返回上一份</b>（不抛异常）。
     */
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

    /**
     * 配置台"刷新清单"按钮走这里（F7）：与启动同一份逻辑，扫完立刻生效。
     */
    public ScanBaseline.ScanResult refresh() {
        return scan();
    }

    /**
     * 单例加锁版重扫（03-UI稿 §5 D24「全局单例加锁」）：同一时刻只跑一轮全类路径扫描，
     * 后来的并发调用直接顶用当前基线（前一轮很快就覆盖了它），不排队、不起第二轮。
     * <p>扫描是反射 + 一次 Redis 写，属阻塞操作，放 {@code boundedElastic}，不占事件循环。
     * <p>失败口径沿用 {@link #scan()} 的 fail-open：任何异常只 WARN 并返回上一份基线，基线不动。
     */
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

    // ------------------------------------------------------------------ 数据类清单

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

    /**
     * 读侧 View / 写侧 Command：按类名后缀分类，后缀本身就是项目里既定的命名约定（实测 47/47 吻合）。
     */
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

    /**
     * 校验注解轨：字段（record 则是组件）上带 {@code @NotNull}/{@code @NotBlank}/{@code @NotEmpty}。
     * 按注解类的简单名匹配，扫描器因此不依赖具体校验实现包。
     */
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

    /**
     * 名字规则就是范围：包名含 {@code .dto.}、类名以 View / Command 结尾、非内部类。
     */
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

    // ------------------------------------------------------------------ 页面 ↔ 数据类

    /**
     * 类全名 → 用到它的页面路径集合。来源是控制器自己声明的东西：类上 {@code @RequestMapping} 前缀
     * + 注入的 Query/Command 服务的方法签名，全程无字符串猜测。
     */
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

    /**
     * 服务方法签名里出现的 View / Command 类，含泛型实参（{@code Mono<PageResponse<SysUserView>>}）。
     */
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

    // ------------------------------------------------------------------ 基线的 Redis 副本

    private void pushToCache(ScanBaseline.ScanResult result) {
        try {
            reactiveRedisCacheHelper.setCache(ScanBaseline.BASELINE_CACHE_KEY, result, BASELINE_TTL)
                    .subscribe(saved -> {
                    }, e -> log.warn("列权限清单写 Redis 失败，内存快照仍然有效：cause={}", e.getMessage()));
        } catch (RuntimeException e) {
            log.warn("列权限清单写 Redis 异常，内存快照仍然有效：cause={}", e.getMessage());
        }
    }

    /**
     * 重启后先顶上一份，避免首请求撞上"还没扫完"。拿不到就算了，重扫马上覆盖（权威来源是重扫）。
     */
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

    // ------------------------------------------------------------------ 内部工具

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
