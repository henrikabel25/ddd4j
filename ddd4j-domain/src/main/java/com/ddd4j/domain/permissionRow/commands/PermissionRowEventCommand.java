package com.ddd4j.domain.permissionRow.commands;

import com.ddd4j.domain.AbstractCommand;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.util.List;

@EqualsAndHashCode(callSuper = true)
@Data
public class PermissionRowEventCommand extends AbstractCommand {

    private String eventAction;

    private Long id;

    private Long roleId;

    private Long menuId;

    private List<Long> deptIds;

    private List<Long> deptTreeIds;

    private List<Long> postIds;

    private List<Long> userIds;
}
