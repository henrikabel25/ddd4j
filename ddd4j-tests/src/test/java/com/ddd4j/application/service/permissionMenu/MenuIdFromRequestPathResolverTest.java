package com.ddd4j.application.service.permissionMenu;

import com.ddd4j.infrastructure.persistence.entity.SysMenuEntity;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * 任务表序号 4（F9）：页面坐标改由服务端按请求路径反查后，"单值归属"这条判定必须锁住。
 * <p>只测纯函数（{@code normalize} 与 {@code onlyParentId}），不连库：跨父节点、无父节点、
 * 路径空白这些"反查不出唯一归属"的输入一律走空结果，由调用方（过滤器 → 不写属性）落地，
 * 与 {@code EntityGroupResolver} 的 D7 口径一致 —— 绝不猜一个坐标。
 */
@DisplayName("F9 服务端坐标反查：路径规范化与单值归属判定")
class MenuIdFromRequestPathResolverTest {

    private static final Long PAGE_ID = 1751801727046000L;

    @Test
    @DisplayName("路径规范化：null 与全空白规范化不出（不写属性，控制器拿 null）")
    void normalizesBlankPathToNull() {
        assertNull(MenuIdFromRequestPathResolver.normalize(null));
        assertNull(MenuIdFromRequestPathResolver.normalize("   "));
        assertEquals("/sys/user/index", MenuIdFromRequestPathResolver.normalize(" /sys/user/index "));
    }

    @Test
    @DisplayName("唯一父节点：直接取该父节点当坐标")
    void takesSingleParentId() {
        Long pageId = MenuIdFromRequestPathResolver.onlyParentId("/sys/user/index", List.of(button(PAGE_ID)));
        assertEquals(PAGE_ID, pageId);
    }

    @Test
    @DisplayName("同一父节点的多个按钮行（重复登记）仍算单值，父子去重后照用")
    void deduplicatesSameParent() {
        Long pageId = MenuIdFromRequestPathResolver.onlyParentId("/sys/user/index",
                List.of(button(PAGE_ID), button(PAGE_ID)));
        assertEquals(PAGE_ID, pageId);
    }

    @Test
    @DisplayName("跨两个父节点 = 单值前提被破坏，反查不到（E3），不猜")
    void ambiguousParentReturnsNull() {
        assertNull(MenuIdFromRequestPathResolver.onlyParentId("/sys/user/index",
                List.of(button(PAGE_ID), button(1751962317100000L))));
    }

    @Test
    @DisplayName("该路径没有登记在任何按钮上（返回空列表）= 反查不到")
    void unregisteredPathReturnsNull() {
        assertNull(MenuIdFromRequestPathResolver.onlyParentId("/sys/userPost/index", List.of()));
    }

    @Test
    @DisplayName("按钮行父节点为空（孤儿数据）= 反查不到，不能拿 null 当坐标往下传")
    void buttonWithoutParentReturnsNull() {
        assertNull(MenuIdFromRequestPathResolver.onlyParentId("/sys/user/index",
                List.of(button(null), button(null))));
    }

    private static SysMenuEntity button(Long parentId) {
        SysMenuEntity entity = new SysMenuEntity();
        entity.setParentId(parentId);
        entity.setMenuType(3);
        entity.setDeleteStatus(false);
        return entity;
    }
}
