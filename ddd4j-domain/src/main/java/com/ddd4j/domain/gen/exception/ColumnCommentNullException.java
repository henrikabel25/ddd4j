package com.ddd4j.domain.gen.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class ColumnCommentNullException extends DomainException {

    public ColumnCommentNullException() {
        super(ErrorCode.GEN_INFO_COLUMN_COMMENT_NULL);
    }
}
