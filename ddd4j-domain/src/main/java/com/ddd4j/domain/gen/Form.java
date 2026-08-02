package com.ddd4j.domain.gen;

import com.ddd4j.domain.gen.exception.FormComponentNullException;
import com.ddd4j.domain.gen.exception.FormRequiredNullException;
import com.ddd4j.domain.gen.exception.FormVisibleNullException;
import org.springframework.util.ObjectUtils;

public record Form(Byte formComponent, Boolean formVisible, Boolean formRequired) {

    public Form {
        if (ObjectUtils.isEmpty(formComponent)) {
            throw new FormComponentNullException();
        }
        if (ObjectUtils.isEmpty(formVisible)) {
            throw new FormVisibleNullException();
        }
        if (ObjectUtils.isEmpty(formRequired)) {
            throw new FormRequiredNullException();
        }
    }
}
