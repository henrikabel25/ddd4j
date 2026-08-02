package com.ddd4j.domain.dict.exception;

import com.ddd4j.domain.DomainException;
import com.ddd4j.domain.util.ErrorCode;

public class DictItemLabelNullException extends DomainException {

    public DictItemLabelNullException() {
        super(ErrorCode.DICT_ITEM_LABEL_NULL);
    }
}
