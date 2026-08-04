package com.ddd4j.domain.gen.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class PackageNameNullException extends DomainException {

    public PackageNameNullException() {
        super(ErrorCode.GEN_INFO_PACKAGE_NAME_NULL);
    }
}
