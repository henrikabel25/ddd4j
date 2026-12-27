package com.ddd4j.domain.post.commands;

import com.ddd4j.domain.AbstractCommand;
import lombok.Data;
import lombok.EqualsAndHashCode;

@EqualsAndHashCode(callSuper = true)
@Data
public class SysPostUpdateCommand extends AbstractCommand {

    private String postCode;

    private String postName;

    private Long parentId;

    private Integer sortOrder;

    private Boolean postStatus;
}
