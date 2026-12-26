package com.ddd4j.domain.request.commands;

import com.ddd4j.domain.AbstractCommand;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDateTime;

@EqualsAndHashCode(callSuper = true)
@Data
public class RequestIdUseCommand extends AbstractCommand {

    private String usedApi;

    private String createBy;

    private LocalDateTime createTime;
}
