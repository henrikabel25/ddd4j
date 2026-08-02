package com.ddd4j.domain.event;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;
public class EventSourcingException extends DomainException {

    public EventSourcingException(ErrorCode errorCode, Object... args) {
        super(errorCode, args);
    }
}
