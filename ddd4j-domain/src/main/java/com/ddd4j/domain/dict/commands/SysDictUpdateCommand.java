package com.ddd4j.domain.dict.commands;

import com.ddd4j.domain.AbstractCommand;
import lombok.Data;
import lombok.EqualsAndHashCode;

@EqualsAndHashCode(callSuper = true)
@Data
public class SysDictUpdateCommand extends AbstractCommand {

    private String dictName;

    private String dictCode;

    private Integer sortOrder;

    private Boolean dictStatus;
}
