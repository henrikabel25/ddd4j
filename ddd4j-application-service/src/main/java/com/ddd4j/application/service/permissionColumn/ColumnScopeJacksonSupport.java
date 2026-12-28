package com.ddd4j.application.service.permissionColumn;

import lombok.RequiredArgsConstructor;
import org.springframework.boot.jackson.autoconfigure.JsonMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonGenerator;
import tools.jackson.databind.BeanDescription;
import tools.jackson.databind.SerializationConfig;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.ValueSerializer;
import tools.jackson.databind.module.SimpleModule;
import tools.jackson.databind.ser.BeanPropertyWriter;
import tools.jackson.databind.ser.ValueSerializerModifier;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

@Configuration
@RequiredArgsConstructor
public class ColumnScopeJacksonSupport {

    private final ScanBaseline scanBaseline;

    @Bean
    public JsonMapperBuilderCustomizer columnScopeJacksonCustomizer() {
        return builder -> {
            SimpleModule module = new SimpleModule("column-scope");
            module.addSerializer(ColumnScopedPageResponse.class, new ScopedPageResponseSerializer(scanBaseline));
            module.setSerializerModifier(new HiddenFieldSerializerModifier());
            builder.addModule(module);
        };
    }

    static final class HiddenFieldSerializerModifier extends ValueSerializerModifier {

        @Override
        public List<BeanPropertyWriter> changeProperties(SerializationConfig config, BeanDescription.Supplier beanDesc,
                                                        List<BeanPropertyWriter> beanProperties) {
            List<BeanPropertyWriter> scoped = new ArrayList<>(beanProperties.size());
            for (BeanPropertyWriter writer : beanProperties) {
                scoped.add(new HiddenAwarePropertyWriter(writer));
            }
            return scoped;
        }
    }

    private static final class HiddenAwarePropertyWriter extends BeanPropertyWriter {

        private final String fieldName;

        HiddenAwarePropertyWriter(BeanPropertyWriter base) {
            super(base);
            this.fieldName = base.getName();
        }

        @Override
        public void serializeAsProperty(Object bean, JsonGenerator gen, SerializationContext ctxt) throws Exception {
            if (ctxt.getAttribute(ColumnScope.JACKSON_ATTRIBUTE) instanceof ColumnScope scope
                    && scope.isHidden(bean.getClass(), fieldName)) {
                return;
            }
            super.serializeAsProperty(bean, gen, ctxt);
        }
    }

    static final class ScopedPageResponseSerializer extends ValueSerializer<ColumnScopedPageResponse> {

        private final ScanBaseline scanBaseline;

        ScopedPageResponseSerializer(ScanBaseline scanBaseline) {
            this.scanBaseline = scanBaseline;
        }

        @Override
        public void serialize(ColumnScopedPageResponse page, JsonGenerator gen, SerializationContext ctxt)
                throws JacksonException {
            gen.writeStartObject();
            gen.writeName("items");
            ctxt.writeValue(gen, page.getItems());
            gen.writeNumberProperty("total", page.getTotal());
            gen.writeNumberProperty("pageNum", page.getPageNum());
            gen.writeNumberProperty("pageSize", page.getPageSize());
            ColumnScope scope = ctxt.getAttribute(ColumnScope.JACKSON_ATTRIBUTE) instanceof ColumnScope resolved
                    ? resolved
                    : ColumnScope.none();
            String className = classNameOf(page, scope);
            Set<String> hidden = className == null ? Set.of() : scope.hiddenFields(className);
            gen.writeBooleanProperty("all", hidden.isEmpty());
            gen.writeArrayPropertyStart("visibleFields");
            for (String field : visibleFields(className, hidden)) {
                gen.writeString(field);
            }
            gen.writeEndArray();
            gen.writeEndObject();
        }

        private String classNameOf(ColumnScopedPageResponse page, ColumnScope scope) {
            if (page.getItems() != null) {
                for (Object item : page.getItems()) {
                    if (item != null) {
                        return item.getClass().getName();
                    }
                }
            }
            return scope.classNames().stream().findFirst().orElse(null);
        }

        private List<String> visibleFields(String className, Set<String> hidden) {
            if (className == null) {
                return List.of();
            }
            return scanBaseline.scanned(className)
                    .map(scanned -> scanned.fieldNames().stream()
                            .filter(field -> !hidden.contains(field))
                            .toList())
                    .orElse(List.of());
        }
    }
}
