package com.ddd4j.application.service.permissionColumn;

import com.ddd4j.domain.permissionColumn.exception.PermissionColumnNewFieldUnconfirmedException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 列权限的<b>数据类清单</b>（进程内快照）：代码里有哪些 View / Command、每个类有哪些字段、
 * 哪些必填、哪些是结构字段、哪个页面在用哪份数据。三处共用这一份产物，禁止各算各的：
 * <ul>
 *   <li>保存规则时的类名合法性判据（1972）与授权上界（D21②：不能授出自己代码里都不存在的字段）；</li>
 *   <li>写侧"这个字段是代码新增的、owner 还没确认过"判定（1975，{@link #requireConfirmed}）；</li>
 *   <li>配置台"数据清单"的分组数据源（D24 基线）。</li>
 * </ul>
 *
 * <h2>权威来源永远是重扫</h2>
 * 本类只持有内存快照，内容全部由 {@link ColumnInventoryScanner#scan()} 现扫。
 * Redis 那一份（单键 {@value #BASELINE_CACHE_KEY}）只为多实例共享与重启后先有东西可用，
 * 拉不回来、反序列化失败都只 warn —— 清单缺失的后果是"按 fail-open 全可见"，
 * 绝不能变成"启动失败"或"接口 500"（C-3）。
 */
@Slf4j
@Component
public class ScanBaseline {

    /**
     * 基线的 Redis 单键：全局一份，无 TTL 语义（每次刷新覆盖）。
     */
    public static final String BASELINE_CACHE_KEY = "col:baseline:v1";

    private final AtomicReference<ScanResult> snapshot = new AtomicReference<>(ScanResult.empty());

    public ScanResult current() {
        return snapshot.get();
    }

    /**
     * 整份替换：扫描是幂等的重算，不做增量合并，避免改名后的孤儿条目留在清单里。
     */
    void publish(ScanResult result) {
        if (result != null) {
            snapshot.set(result);
        }
    }

    public Set<String> knownClassNames() {
        return current().classesByName().keySet();
    }

    public boolean isKnown(String className) {
        return className != null && current().classesByName().containsKey(className.trim());
    }

    public Optional<ScannedClass> scanned(String className) {
        return className == null ? Optional.empty()
                : Optional.ofNullable(current().classesByName().get(className.trim()));
    }

    public Optional<ScannedClass> scanned(Class<?> type) {
        return type == null ? Optional.empty() : scanned(type.getName());
    }

    public Set<String> fieldNames(Class<?> type) {
        return scanned(type).map(ScannedClass::fieldNamesAsSet).orElse(Set.of());
    }

    /**
     * 置灰集 = 结构字段 ∪ 必填字段（D6 + D11）。配置台据此决定哪些字段不许打叉，
     * 顺序固定（结构在前）便于逐页比对。
     */
    public Set<String> lockedFields(Class<?> type) {
        return scanned(type).map(scanned -> {
            Set<String> locked = new LinkedHashSet<>(scanned.structFields());
            locked.addAll(scanned.requiredFields());
            return Collections.unmodifiableSet(locked);
        }).orElse(Set.of());
    }

    public Set<String> pagePaths() {
        return current().classesByPage().keySet();
    }

    /**
     * 某页面用到的数据类（D21② 的上界来源）。空集 = 该页在本轮扫描里没有任何绑定，
     * 调用方据此降级（红字提示 / 不拦），不许当成"这页没数据"处理。
     */
    public Set<String> classNamesOfPage(String pagePath) {
        return pagePath == null ? Set.of()
                : current().classesByPage().getOrDefault(pagePath.trim(), Set.of());
    }

    /**
     * 某数据类所属的页面路径集合（D21② 反查入口）。空集 = 该类不在扫描清单里，
     * 或扫描时未绑定到任何页面（调用方按 fail-open 处理，不拦）。
     */
    public Set<String> pagePathsOf(String className) {
        return scanned(className).map(ScannedClass::pagePaths).orElse(Set.of());
    }

    /**
     * 检测失效规则：返回 permission_column 中存在但不在扫描清单里的 target_class。
     * 调用方负责从数据库查出具体规则行，本方法只提供"哪些类已失效"的集合。
     */
    public Set<String> findStaleClasses(java.util.Collection<String> actualTargetClasses) {
        if (actualTargetClasses == null || actualTargetClasses.isEmpty()) {
            return Set.of();
        }
        Set<String> known = knownClassNames();
        return actualTargetClasses.stream()
                .filter(tc -> tc != null && !known.contains(tc))
                .collect(java.util.stream.Collectors.toSet());
    }

    /**
     * 按<b>请求路径</b>取该接口用到的读侧数据类（生效点①的定位入口）：清单里的绑定是
     * 控制器 {@code @RequestMapping} 前缀（如 {@code /sys/user}），请求路径是
     * {@code /sys/user/index}，所以取<b>能匹配上的最长前缀</b>，只留 {@code Source.VIEW}
     * （Command 类是写侧坐标，读响应里不会出现）。
     * <p>空集 = 这条路径在本轮扫描里没有绑定（静态资源、{@code /auth/login}、actuator、
     * 生成模块的临时接口都会走到这里），调用方按 fail-open 原样输出（C-3）。
     * <p>同一个前缀下可能绑多份数据类（一页多份数据是常态），全部返回，由调用方逐类解析屏蔽集。
     */
    public Set<String> viewClassNamesForPath(String requestPath) {
        if (requestPath == null || requestPath.isBlank()) {
            return Set.of();
        }
        String path = requestPath.trim();
        ScanResult snapshot = current();
        String best = null;
        for (String page : snapshot.classesByPage().keySet()) {
            if (page.isEmpty() || !path.startsWith(page)) {
                continue;
            }
            if (best == null || page.length() > best.length()) {
                best = page;
            }
        }
        if (best == null) {
            return Set.of();
        }
        Set<String> views = new LinkedHashSet<>();
        for (String className : snapshot.classesByPage().get(best)) {
            ScannedClass scanned = snapshot.classesByName().get(className);
            if (scanned != null && scanned.source() == ScannedClass.Source.VIEW) {
                views.add(className);
            }
        }
        return views;
    }

    /**
     * 写侧闸门（D4 写侧 / v1 #14）：字段不在基线清单里 = 代码新加的字段，
     * owner 还没在列权限页确认过，此时<b>谁都不能提交它</b>（提权面）。
     * <p>类本身不在清单里则直接放行：那是"扫描没覆盖到的类"（例如本期未纳入的接口返回体），
     * 按 C-3 fail-open，不能因为清单不全就把业务接口打死。
     */
    public void requireConfirmed(Class<?> type, String field) {
        Optional<ScannedClass> scanned = scanned(type);
        if (scanned.isEmpty() || field == null || field.isBlank()) {
            return;
        }
        if (!scanned.get().hasField(field)) {
            throw new PermissionColumnNewFieldUnconfirmedException(field, scanned.get().className());
        }
    }

    /**
     * 一份不可变快照。Redis 里存的就是它的 JSON。
     *
     * @param classesByName  类全名 → 清单条目
     * @param classesByPage  页面路径前缀 → 该页用到的类全名
     * @param scannedAtEpochMillis 本轮扫描完成时刻（仅用于展示与排查"清单是不是老的"）
     * @param costMillis     本轮扫描耗时，启动日志那一行要用它证明没拖住启动
     */
    public record ScanResult(Map<String, ScannedClass> classesByName,
                             Map<String, Set<String>> classesByPage,
                             long scannedAtEpochMillis,
                             long costMillis) {

        public ScanResult {
            classesByName = classesByName == null
                    ? Map.of()
                    : Collections.unmodifiableMap(new LinkedHashMap<>(classesByName));
            Map<String, Set<String>> pages = new LinkedHashMap<>();
            if (classesByPage != null) {
                classesByPage.forEach((page, names) ->
                        pages.put(page, ScannedClass.sorted(new LinkedHashSet<>(names))));
            }
            classesByPage = Collections.unmodifiableMap(pages);
        }

        public static ScanResult empty() {
            return new ScanResult(Map.of(), Map.of(), 0L, 0L);
        }

        public boolean isEmpty() {
            return classesByName.isEmpty();
        }

        public int viewCount() {
            return countBySource(ScannedClass.Source.VIEW);
        }

        public int commandCount() {
            return countBySource(ScannedClass.Source.COMMAND);
        }

        private int countBySource(ScannedClass.Source source) {
            return (int) classesByName.values().stream().filter(item -> item.source() == source).count();
        }

        /**
         * 按类名排序输出，便于逐轮 diff 清单。
         */
        public List<ScannedClass> sortedClasses() {
            return classesByName.values().stream()
                    .sorted((a, b) -> a.className().compareTo(b.className()))
                    .toList();
        }
    }
}
