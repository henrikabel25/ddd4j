package com.ddd4j.application.service.gen;

import com.ddd4j.domain.gen.GenTemplateDomain;
import com.ddd4j.domain.gen.GenTemplateDomainFactory;
import com.ddd4j.domain.gen.TemplateInfo;
import org.springframework.stereotype.Component;

@Component
public class GenTemplateDomainFactoryImpl implements GenTemplateDomainFactory {
    @Override
    public GenTemplateDomain newInstance(TemplateInfo templateInfo) {
        GenTemplateDomain domain = new GenTemplateDomain();
        domain.setTemplateInfo(templateInfo);
        domain.setDeleteStatus(false);
        return domain;
    }
}
