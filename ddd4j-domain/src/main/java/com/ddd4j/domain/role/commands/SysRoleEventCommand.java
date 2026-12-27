package com.ddd4j.domain.role.commands;

import com.ddd4j.domain.AbstractCommand;
import com.fasterxml.jackson.annotation.JsonAlias;
import lombok.Data;
import lombok.EqualsAndHashCode;

@EqualsAndHashCode(callSuper = true)
@Data
public class SysRoleEventCommand extends AbstractCommand {

    private String eventAction;

    private Long id;

    private String roleName;

    private String roleCode;

    private String roleDesc;

    private Boolean roleStatus;

    @JsonAlias("ownerStatus")
    private Boolean roleOwner;

    private Long deptId;
}
