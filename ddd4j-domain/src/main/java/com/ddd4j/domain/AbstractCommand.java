package com.ddd4j.domain;

import lombok.Data;

@Data
public abstract class AbstractCommand {

    private Long requestId;

    private Long entityId;
}
