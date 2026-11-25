package com.ddd4j.application.service.permissionColumn;

import com.ddd4j.application.service.menu.dto.SysMenuView;
import com.ddd4j.application.service.user.dto.SysUserView;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 列权限生效点①（读侧序列化层）的形态验收：<b>一次注册、全局生效</b>，
 * 分页 items / 旁路裸 List / 嵌套树子节点 / 非信封返回体走同一份判定。
 * <p>这里用的是真 {@link ObjectMapper}（由真 customizer 装配）+ 真 {@link SysMenuView}
 * ——它同时带 {@code children: List<SysMenuView>} 与 {@code meta: Meta} 两种嵌套，
 * 能一并证到"递归层同样剔字段"，这是旧 {@code ColumnResponseFilter} 逐调用点做法覆盖不到的形状。
 * <p>只桩 {@link ScanBaseline}（{@code visibleFields} 的字段全集来源），不连库、不起应用。
 */
@DisplayName("F3 序列化层：属性缺失原样、信封现算、嵌套递归同样生效")
class ColumnScopeJacksonSerializeTest {

    private static final String MENU_CLASS = SysMenuView.class.getName();
    private static final String META_CLASS = SysMenuView.Meta.class.getName();

    private ScanBaseline scanBaseline;
    private ObjectMapper mapper;

    @BeforeEach
    void setUp() {
        scanBaseline = Mockito.mock(ScanBaseline.class);
        Mockito.when(scanBaseline.scanned(Mockito.anyString())).thenAnswer(inv -> {
            String className = inv.getArgument(0);
            if (MENU_CLASS.equals(className)) {
                return Optional.of(scannedMenu());
            }
            if (META_CLASS.equals(className)) {
                return Optional.of(scannedMeta());
            }
            return Optional.empty();
        });
        ColumnScopeJacksonSupport support = new ColumnScopeJacksonSupport(scanBaseline);
        Jackson2ObjectMapperBuilder builder = new Jackson2ObjectMapperBuilder();
        support.columnScopeJacksonCustomizer().customize(builder);
        mapper = builder.build();
    }

    private static ScannedClass scannedMenu() {
        return new ScannedClass(MENU_CLASS, ScannedClass.Source.VIEW,
                List.of("api", "children", "component", "deleteStatus", "deptId", "embedded", "hasChildren",
                        "id", "menuStatus", "menuType", "meta", "name", "parentId", "path", "permission", "redirect", "visible"),
                Set.of("name", "menuType"), Set.of("id", "parentId", "deleteStatus"), Set.of("/sys/menu/index"));
    }

    private static ScannedClass scannedMeta() {
        return new ScannedClass(META_CLASS, ScannedClass.Source.VIEW,
                List.of("affixTab", "icon", "noBasicLayout", "order", "title"), Set.of(), Set.of(), Set.of());
    }

    private SysMenuView menu(long id, Long parentId, String name, String path, String component) {
        SysMenuView view = new SysMenuView();
        view.setId(id);
        view.setParentId(parentId);
        view.setName(name);
        view.setPath(path);
        view.setComponent(component);
        view.setApi("/sys/menu/index");
        view.setDeleteStatus(false);
        SysMenuView.Meta meta = new SysMenuView.Meta();
        meta.setTitle(name + "-标题");
        meta.setIcon("icon-" + id);
        meta.setOrder(1);
        view.setMeta(meta);
        return view;
    }

    /** 父→两层子，且子还有子：任何一层漏判都会在 JSON 里留下 path。 */
    private SysMenuView tree() {
        SysMenuView root = menu(1L, null, "系统管理", "/sys", "LAYOUT");
        SysMenuView child = menu(2L, 1L, "用户管理", "/sys/user", "user/index");
        SysMenuView grand = menu(3L, 2L, "用户详情", "/sys/user/detail", "user/detail");
        child.setChildren(List.of(grand));
        root.setChildren(List.of(child));
        return root;
    }

    private String write(Object value, ColumnScope scope) throws Exception {
        var writer = mapper.writer();
        if (scope != null) {
            writer = writer.withAttribute(ColumnScope.JACKSON_ATTRIBUTE, scope);
        }
        return writer.writeValueAsString(value);
    }

    @Test
    @DisplayName("取不到作用域（内部 convertValue、未走过滤器链）＝原样输出，一个字段都不少")
    void withoutAttributeWritesEverything() throws Exception {
        String json = write(List.of(menu(1L, null, "系统管理", "/sys", "LAYOUT")), null);

        assertTrue(json.contains("\"path\":\"/sys\""), "无属性时必须原样：" + json);
        assertTrue(json.contains("\"component\":\"LAYOUT\""));
    }

    @Test
    @DisplayName("作用域为空（没配过规则）＝原样输出，与无属性同效")
    void emptyScopeWritesEverything() throws Exception {
        String json = write(List.of(menu(1L, null, "系统管理", "/sys", "LAYOUT")), ColumnScope.none());

        assertTrue(json.contains("\"path\":\"/sys\""), "空作用域＝全部可见：" + json);
    }

    @Test
    @DisplayName("裸 List 旁路接口：命中的字段整段消失，未命中的字段照常")
    void bareListIsMaskedToo() throws Exception {
        ColumnScope scope = ColumnScope.of(Map.of(MENU_CLASS, Set.of("path")));

        String json = write(List.of(menu(1L, null, "系统管理", "/sys", "LAYOUT")), scope);

        assertFalse(json.contains("\"path\""), "旁路接口不该走另一套口径：" + json);
        assertTrue(json.contains("\"component\":\"LAYOUT\""));
        assertTrue(json.contains("\"name\":\"系统管理\""));
    }

    @Test
    @DisplayName("嵌套集合与嵌套对象每一层都判：children 递归两层、meta 子对象同样剔字段")
    void nestedChildrenAndNestedObjectAreMasked() throws Exception {
        ColumnScope scope = ColumnScope.of(Map.of(
                MENU_CLASS, Set.of("path"),
                META_CLASS, Set.of("icon")));

        String json = write(List.of(tree()), scope);

        assertFalse(json.contains("\"path\""), "子节点漏判：每层都该无 path：" + json);
        assertFalse(json.contains("\"icon\""), "meta 子对象漏判：" + json);
        assertEquals(3, json.split("\"component\"", -1).length - 1, "三层节点都要还在：" + json);
        assertEquals(3, json.split("\"title\"", -1).length - 1, "未叉字段数量不该变：" + json);
    }

    @Test
    @DisplayName("分页信封：items 剔字段，all/visibleFields 按同一份作用域现算，键序不变且无 fieldLabels")
    void pageEnvelopeIsComputedFromTheSameScope() throws Exception {
        ColumnScopedPageResponse page = new ColumnScopedPageResponse(List.of(tree()), 1, 1, 10);
        ColumnScope scope = ColumnScope.of(Map.of(MENU_CLASS, Set.of("path")));

        String json = write(page, scope);
        JsonNode node = mapper.readTree(json);

        List<String> keys = new ArrayList<>();
        node.fieldNames().forEachRemaining(keys::add);
        assertEquals(List.of("items", "total", "pageNum", "pageSize", "all", "visibleFields"), keys);
        assertFalse(json.contains("\"fieldLabels\""), "fieldLabels 已摘除");
        assertFalse(json.contains("\"path\""), "信封内 items 同样剔字段：" + json);
        assertFalse(node.get("all").asBoolean(), "有屏蔽就不能报 all=true：" + node.get("all"));
        List<String> visible = new ArrayList<>();
        node.get("visibleFields").forEach(v -> visible.add(v.asText()));
        assertFalse(visible.contains("path"), "visibleFields 该剔 path：" + visible);
        assertTrue(visible.containsAll(List.of("component", "id", "deleteStatus")),
                "未叉字段与结构字段该留下：" + visible);
    }

    @Test
    @DisplayName("0 行分页（回收站翻页）：靠作用域定位那份数据，all/visibleFields 仍现算")
    void emptyPageFallsBackToScopeClass() throws Exception {
        ColumnScopedPageResponse page = new ColumnScopedPageResponse(List.of(), 0, 1, 10);
        ColumnScope scope = ColumnScope.of(Map.of(MENU_CLASS, Set.of("path")));

        String json = write(page, scope);
        var node = mapper.readTree(json);

        assertFalse(node.get("all").asBoolean(), "有屏蔽就不能报 all=true");
        List<String> visible = new ArrayList<>();
        node.get("visibleFields").forEach(v -> visible.add(v.asText()));
        assertFalse(visible.contains("path"), "visibleFields 该剔 path：" + visible);
        assertTrue(visible.contains("component"), "visibleFields 该留未叉字段：" + visible);
    }

    @Test
    @DisplayName("别的类不受牵连：作用域里只有 SysMenuView 时 SysUserView 原样")
    void otherClassesStayUntouched() throws Exception {
        SysUserView user = new SysUserView();
        user.setId(9L);
        user.setUsername("e2ef3");
        user.setPhone("13900000000");
        ColumnScope scope = ColumnScope.of(Map.of(MENU_CLASS, Set.of("path")));

        String json = write(new ColumnScopedPageResponse(List.of(user), 1, 1, 10), scope);

        assertTrue(json.contains("\"phone\":\"13900000000\""), "按类分片的判定不能外溢：" + json);
    }
}
