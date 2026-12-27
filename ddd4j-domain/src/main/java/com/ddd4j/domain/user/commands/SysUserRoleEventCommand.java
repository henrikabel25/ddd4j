package com.ddd4j.domain.user.commands;

import com.ddd4j.domain.AbstractCommand;
import lombok.Data;
import lombok.EqualsAndHashCode;

@EqualsAndHashCode(callSuper = true)
@Data
public class SysUserRoleEventCommand extends AbstractCommand {

    private String eventAction;

    private Long id;

    private Long userId;

    private Long roleId;

    private Long deptId;
}
