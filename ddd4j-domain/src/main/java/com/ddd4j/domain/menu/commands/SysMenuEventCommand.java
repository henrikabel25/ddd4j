package com.ddd4j.domain.menu.commands;

import com.ddd4j.domain.AbstractCommand;
import lombok.Data;
import lombok.EqualsAndHashCode;

@EqualsAndHashCode(callSuper = true)
@Data
public class SysMenuEventCommand extends AbstractCommand {

    private String eventAction;

    private Long id;

    private Long parentId;

    private String name;

    private String path;

    private String component;

    private String redirect;

    private String api;

    private String permission;

    private Integer order;

    private String title;

    private Boolean affixTab;

    private Boolean noBasicLayout;

    private String icon;

    private Integer menuType;

    private Boolean visible;

    private Boolean embedded;

    private Boolean menuStatus;

    private Long deptId;

    private String parentTreePath;

    private Integer depth;

    private String treePath;
}
