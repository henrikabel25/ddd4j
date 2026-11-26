package com.ddd4j.application.service.permissionColumn;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.BeanDescription;
import com.fasterxml.jackson.databind.JsonSerializer;
import com.fasterxml.jackson.databind.SerializationConfig;
import com.fasterxml.jackson.databind.SerializerProvider;
import com.fasterxml.jackson.databind.module.SimpleModule;
import com.fasterxml.jackson.databind.ser.BeanPropertyWriter;
import com.fasterxml.jackson.databind.ser.BeanSerializerModifier;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.jackson.Jackson2ObjectMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

@Configuration
@RequiredArgsConstructor
public class ColumnScopeJacksonSupport {

    private final ScanBaseline scanBaseline;

    @Bean
    public Jackson2ObjectMapperBuilderCustomizer columnScopeJacksonCustomizer() {
        return builder -> {
            SimpleModule module = new SimpleModule("column-scope");
            module.addSerializer(ColumnScopedPageResponse.class, new ScopedPageResponseSerializer(scanBaseline));
            module.setSerializerModifier(new HiddenFieldSerializerModifier());
            builder.modulesToInstall(module);
        };
    }

    static final class HiddenFieldSerializerModifier extends BeanSerializerModifier {

        @Override
        public List<BeanPropertyWriter> changeProperties(SerializationConfig config, BeanDescription beanDesc,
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
        public void serializeAsField(Object bean, JsonGenerator gen, SerializerProvider prov) throws Exception {
            if (prov.getAttribute(ColumnScope.JACKSON_ATTRIBUTE) instanceof ColumnScope scope
                    && scope.isHidden(bean.getClass(), fieldName)) {
                return;
            }
            super.serializeAsField(bean, gen, prov);
        }
    }

    static final class ScopedPageResponseSerializer extends JsonSerializer<ColumnScopedPageResponse> {

        private final ScanBaseline scanBaseline;

        ScopedPageResponseSerializer(ScanBaseline scanBaseline) {
            this.scanBaseline = scanBaseline;
        }

        @Override
        public void serialize(ColumnScopedPageResponse page, JsonGenerator gen, SerializerProvider prov)
                throws IOException {
            gen.writeStartObject();
            gen.writeFieldName("items");
            prov.defaultSerializeValue(page.getItems(), gen);
            gen.writeNumberField("total", page.getTotal());
            gen.writeNumberField("pageNum", page.getPageNum());
            gen.writeNumberField("pageSize", page.getPageSize());
            ColumnScope scope = prov.getAttribute(ColumnScope.JACKSON_ATTRIBUTE) instanceof ColumnScope resolved
                    ? resolved
                    : ColumnScope.none();
            String className = classNameOf(page, scope);
            Set<String> hidden = className == null ? Set.of() : scope.hiddenFields(className);
            gen.writeBooleanField("all", hidden.isEmpty());
            gen.writeArrayFieldStart("visibleFields");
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
