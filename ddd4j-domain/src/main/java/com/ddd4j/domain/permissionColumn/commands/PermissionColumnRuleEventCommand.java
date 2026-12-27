package com.ddd4j.domain.permissionColumn.commands;

import com.ddd4j.domain.AbstractCommand;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.util.List;

@EqualsAndHashCode(callSuper = true)
@Data
public class PermissionColumnRuleEventCommand extends AbstractCommand {

    private String eventAction;

    private Long id;

    private Long menuId;

    private String targetClass;

    private String action;

    private List<Long> roleIds;

    private List<Long> deptIds;

    private List<Long> deptTreeIds;

    private List<Long> postIds;

    private List<Long> userIds;

    private List<String> excludedFields;
}
