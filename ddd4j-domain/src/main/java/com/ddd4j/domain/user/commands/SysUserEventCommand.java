package com.ddd4j.domain.user.commands;

import com.ddd4j.domain.AbstractCommand;
import lombok.Data;
import lombok.EqualsAndHashCode;

@EqualsAndHashCode(callSuper = true)
@Data
public class SysUserEventCommand extends AbstractCommand {

    private String eventAction;

    private Long id;

    private String username;

    private String password;

    private String phone;

    private String avatar;

    private String email;

    private Boolean sex;

    private Boolean lockStatus;

    private Long deptId;

    private Boolean deleteStatus;
}
