package com.ddd4j.domain.gen;

import com.ddd4j.domain.gen.exception.TemplateContentNullException;
import com.ddd4j.domain.gen.exception.TemplateNameNullException;
import org.springframework.util.ObjectUtils;

public record TemplateInfo(String templateName, String templateContent) {

    public TemplateInfo {
        if (ObjectUtils.isEmpty(templateName)) {
            throw new TemplateNameNullException();
        }
        if (ObjectUtils.isEmpty(templateContent)) {
            throw new TemplateContentNullException();
        }
    }
}
