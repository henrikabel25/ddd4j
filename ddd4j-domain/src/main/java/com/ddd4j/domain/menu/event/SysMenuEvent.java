package com.ddd4j.domain.menu.event;

import com.ddd4j.domain.event.ActionDomainEvent;
import lombok.Data;
import lombok.EqualsAndHashCode;

@EqualsAndHashCode(callSuper = true)
@Data
public class SysMenuEvent extends ActionDomainEvent {

    private Long parentId;

    private Integer depth;

    private String treePath;

    private String name;

    private String menuRedirect;

    private String menuPath;

    private String component;

    private Boolean affixTab;

    private Boolean noBasicLayout;

    private Boolean embedded;

    private String permission;

    private String api;

    private Integer sortOrder;

    private String title;

    private String icon;

    private Integer menuType;

    private Boolean visible;

    private Boolean menuStatus;

    private Long deptId;

    private Boolean deleteStatus;
}
