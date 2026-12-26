package com.ddd4j.domain.request.commands;

import com.ddd4j.domain.AbstractCommand;
import lombok.Data;
import lombok.EqualsAndHashCode;

@EqualsAndHashCode(callSuper = true)
@Data
public class RequestIdRepeatCommand extends AbstractCommand {

    private String attemptedApi;
}
