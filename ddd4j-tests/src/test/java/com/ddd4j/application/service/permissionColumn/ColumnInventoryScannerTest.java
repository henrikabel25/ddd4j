package com.ddd4j.application.service.permissionColumn;

import com.ddd4j.domain.permissionColumn.exception.PermissionColumnNewFieldUnconfirmedException;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 任务表序号 2 的窄验收（`04-开发文档.md` F2 验收 1–4）。
 * <p>不连库、不起 Spring 上下文：扫描器只依赖反射。Redis 副本传 null，走的正是
 * "写缓存失败只 warn、内存快照照常发布"那条 fail-open 分支（验收 3 顺手一起证）。
 */
@DisplayName("F2 数据类扫描：清单、字段、必填、结构、页面绑定、失败不拖启动")
class ColumnInventoryScannerTest {

    private static final String SYS_USER_VIEW = "com.ddd4j.application.service.user.dto.SysUserView";
    private static final String SYS_USER_COMMAND = "com.ddd4j.application.service.user.dto.SysUserCommand";
    private static final String SYS_DEPT_VIEW = "com.ddd4j.application.service.dept.dto.SysDeptView";
    private static final String SYS_ROLE_VIEW = "com.ddd4j.application.service.role.dto.SysRoleView";
    private static final String GEN_TABLE_INFO_VIEW = "com.ddd4j.application.service.gen.dto.GenTableInfoView";
    private static final String SAVE_ROLE_GRANTS_COMMAND =
            "com.ddd4j.application.service.permissionRow.dto.SaveRoleGrantsCommand";

    private static ScanBaseline baseline;
    private static Class<?> sysUserView;

    @BeforeAll
    static void scanOnce() throws Exception {
        baseline = new ScanBaseline();
        new ColumnInventoryScanner(baseline, null).scan();
        sysUserView = Class.forName(SYS_USER_VIEW);
    }

    @Test
    @DisplayName("验收 1：清单非空，View / Command 两类都扫到，计数与来源自洽")
    void scansBothViewsAndCommands() {
        ScanBaseline.ScanResult result = baseline.current();
        assertFalse(result.isEmpty(), "清单不该为空");
        assertEquals(result.classesByName().size(), result.viewCount() + result.commandCount(),
                "每个条目都要能归到 View 或 Command");
        assertTrue(result.viewCount() >= 20, "实测 View 类 28 个，量级掉了说明扫描范围窄了：" + result.viewCount());
        assertTrue(result.commandCount() >= 15, "实测 Command 类 19 个，量级掉了说明扫描范围窄了："
                + result.commandCount());
        assertTrue(result.costMillis() < 10_000L, "扫描本身要快，否则启动自检一定拖住请求："
                + result.costMillis() + " ms");
    }

    @Test
    @DisplayName("验收 2：SysUserView 字段 = 源码字段，必填含 username，结构含 id/version/deleteStatus")
    void reportsSysUserViewExactly() {
        ScannedClass scanned = baseline.scanned(SYS_USER_VIEW).orElseThrow();
        assertEquals(List.of("id", "username", "password", "phone", "avatar", "email",
                "sex", "lockStatus", "deptId", "deleteStatus", "version"), scanned.fieldNames());
        assertEquals(ScannedClass.Source.VIEW, scanned.source());
        assertTrue(scanned.requiredFields().contains("username"), "内置页面必填没落到类上：" + scanned.requiredFields());
        assertTrue(scanned.structFields().containsAll(Set.of("id", "version", "deleteStatus")),
                "结构字段单一来源失效：" + scanned.structFields());
        assertFalse(scanned.requiredFields().contains("id"), "结构字段不该重复计进必填，置灰集会重复");
        assertFalse(scanned.hasField("nickname"), "清单里不该凭空多出源码没有的字段");
    }

    @Test
    @DisplayName("验收 2 附带：写侧 Command 在册（同一份数据的读写是两条规则）")
    void reportsSysUserCommand() {
        ScannedClass scanned = baseline.scanned(SYS_USER_COMMAND).orElseThrow();
        assertEquals(ScannedClass.Source.COMMAND, scanned.source());
        assertTrue(scanned.hasField("username") && scanned.hasField("deptId"), scanned.fieldNames().toString());
        assertTrue(scanned.requiredFields().contains("username"), scanned.requiredFields().toString());
    }

    @Test
    @DisplayName("验收 2 附带：必填的第二条静态轨——字段上的校验注解（SaveRoleGrantsCommand 带 @NotNull）")
    void readsValidationAnnotations() {
        ScannedClass scanned = baseline.scanned(SAVE_ROLE_GRANTS_COMMAND).orElseThrow();
        assertTrue(scanned.requiredFields().contains("roleId"), "注解轨必填没扫到：" + scanned.requiredFields());
    }

    @Test
    @DisplayName("验收 1 附带：抽查 SysDeptView / GenTableInfoView 在册，结构集只取实际存在的交集")
    void spotChecksOtherPages() {
        ScannedClass dept = baseline.scanned(SYS_DEPT_VIEW).orElseThrow();
        assertTrue(dept.hasField("deptName") && dept.hasField("children"), dept.fieldNames().toString());
        assertTrue(dept.structFields().contains("parentId"), dept.structFields().toString());
        assertTrue(dept.requiredFields().contains("deptName"), dept.requiredFields().toString());

        ScannedClass genTable = baseline.scanned(GEN_TABLE_INFO_VIEW).orElseThrow();
        assertTrue(genTable.hasField("tableName") && genTable.hasField("tableComment"),
                genTable.fieldNames().toString());
        assertFalse(genTable.structFields().contains("id"),
                "information_schema 的表清单没有 id 字段，结构集必须是交集而不是常量全集");
    }

    @Test
    @DisplayName("验收 1 附带：页面 ↔ 数据类（键是控制器 @RequestMapping 前缀，值含读写两类）")
    void bindsPagesToDataClasses() {
        assertFalse(baseline.pagePaths().isEmpty(), "页面清单为空，说明控制器扫描没跑通");
        assertTrue(baseline.classNamesOfPage("/sys/user").contains(SYS_USER_VIEW),
                () -> "/sys/user 没绑到 SysUserView，本轮页面清单=" + baseline.pagePaths());
        assertTrue(baseline.classNamesOfPage("/sys/user").contains(SYS_USER_COMMAND),
                "写侧类也要绑页面，配置台的命令字段清单靠它");
        assertTrue(baseline.classNamesOfPage("/gen/table").contains(GEN_TABLE_INFO_VIEW),
                "生成模块的页面绑定是 A16（零改动受保护）的依据");
        // 页面与数据类是多对多（实测菜单页要读角色清单），授权上界按"该页绑定的类全集"判，不能只取主类
        assertTrue(baseline.classNamesOfPage("/sys/menu").contains(SYS_ROLE_VIEW),
                "菜单页应绑到 SysRoleView，绑定关系漏了会让序号 10 的上界判错");
        assertTrue(baseline.scanned(SYS_USER_VIEW).orElseThrow().pagePaths().contains("/sys/user"),
                "类一侧与页面一侧的绑定必须一致，否则配置台两处显示会打架");
    }

    @Test
    @DisplayName("验收 3：重扫是整份替换，不增量合并；失败时沿用上一份（C-3）")
    void rescanReplacesWholeSnapshot() throws Exception {
        ColumnInventoryScanner scanner = new ColumnInventoryScanner(baseline, null);
        ScanBaseline.ScanResult first = baseline.current();
        ScanBaseline.ScanResult second = scanner.scan();
        assertEquals(first.classesByName().keySet(), second.classesByName().keySet(), "同一份代码两次扫描结果要一致");
        assertSame(baseline.current(), second);
        // 结构字段清单是常量集（D6 硬豁免），与本轮扫描成败无关
        assertTrue(ColumnInventoryScanner.STRUCT_FIELDS.containsAll(
                List.of("id", "parentId", "children", "hasChildren", "version", "deleteStatus")));
    }

    @Test
    @DisplayName("验收 3 附带：基线里没有的类放行（C-3），在册的类出现新字段才报 1975（D4 写侧）")
    void requireConfirmedOnlyGuardsKnownClasses() {
        assertDoesNotThrow(() -> baseline.requireConfirmed(UnscannedDto.class, "whatever"),
                "扫描没覆盖到的类不能把业务接口打死");
        assertDoesNotThrow(() -> baseline.requireConfirmed(sysUserView, "username"));
        PermissionColumnNewFieldUnconfirmedException thrown = assertThrows(
                PermissionColumnNewFieldUnconfirmedException.class,
                () -> baseline.requireConfirmed(sysUserView, "salary"));
        assertTrue(thrown.getMessage().contains("newFieldUnconfirmed"), "异常要带 i18n key，文案由出口层按语言渲染");
        assertEquals(1975, thrown.getCode(), "新增字段未确认必须是 1975，不能与屏蔽字段 1974 混用");
        assertEquals(List.of("salary", SYS_USER_VIEW), List.of(thrown.getArgs()),
                "报错要带上是哪个字段、哪份数据类，否则用户不知道该确认什么");
    }

    @Test
    @DisplayName("验收 4：置灰集 = 结构 ∪ 必填，按字典序稳定输出")
    void lockedFieldsAreStable() {
        Set<String> locked = baseline.lockedFields(sysUserView);
        assertTrue(locked.containsAll(Set.of("id", "version", "deleteStatus", "username")), locked.toString());
        // 与既有口径一致：先结构字段（字典序）再必填（字典序），两段各自稳定，逐页 diff 才对得上
        List<String> ordered = List.copyOf(locked);
        ScannedClass scanned = baseline.scanned(SYS_USER_VIEW).orElseThrow();
        List<String> structPart = ordered.subList(0, scanned.structFields().size());
        assertEquals(scanned.structFields().stream().sorted().toList(), structPart, "前段必须是字典序的结构字段");
        List<String> requiredPart = ordered.subList(structPart.size(), ordered.size());
        assertEquals(requiredPart.stream().sorted().toList(), requiredPart, "后段必须是字典序的必填字段");
        assertEquals(scanned.requiredFields().stream().sorted().toList(), requiredPart);
    }

    /**
     * 清单里不存在的类，用来证明 fail-open（内部类名带 {@code $}，本就被扫描范围排除）。
     */
    private static final class UnscannedDto {
    }
}
