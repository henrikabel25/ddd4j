package com.ddd4j.domain.gen.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class ModuleNameNullException extends DomainException {

    public ModuleNameNullException() {
        super(ErrorCode.GEN_INFO_MODULE_NAME_NULL);
    }
}
