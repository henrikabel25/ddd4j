package com.ddd4j.domain.gen;

import com.ddd4j.domain.AbstractDomainMask;
import lombok.Data;
import lombok.EqualsAndHashCode;

@EqualsAndHashCode(callSuper = true)
@Data
public class GenTemplateDomain extends AbstractDomainMask {

    private TemplateId id;

    private TemplateInfo templateInfo;

    public void create() {}

    public void update(TemplateInfo templateInfo) {
        this.templateInfo = templateInfo;
    }

    public void delete() {
        super.setDeleteStatus(true);
    }

    public void restore() {
        super.setDeleteStatus(false);
    }
}
