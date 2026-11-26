package com.ddd4j.spikes.columnscope;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.BeanDescription;
import com.fasterxml.jackson.databind.SerializationConfig;
import com.fasterxml.jackson.databind.SerializerProvider;
import com.fasterxml.jackson.databind.ser.BeanPropertyWriter;
import com.fasterxml.jackson.databind.ser.BeanSerializerModifier;

import java.util.ArrayList;
import java.util.List;

class ColumnScopeSpikeModifier extends BeanSerializerModifier {

    @Override
    public List<BeanPropertyWriter> changeProperties(SerializationConfig config, BeanDescription beanDesc,
            List<BeanPropertyWriter> beanProperties) {
        List<BeanPropertyWriter> scoped = new ArrayList<>(beanProperties.size());
        for (BeanPropertyWriter writer : beanProperties) {
            scoped.add(new ScopedBeanPropertyWriter(writer));
        }
        return scoped;
    }

    private static final class ScopedBeanPropertyWriter extends BeanPropertyWriter {

        private final String fieldName;

        ScopedBeanPropertyWriter(BeanPropertyWriter base) {
            super(base);
            this.fieldName = base.getName();
        }

        @Override
        public void serializeAsField(Object bean, JsonGenerator gen, SerializerProvider prov) throws Exception {
            if (hidden(bean, prov)) {
                return;
            }
            super.serializeAsField(bean, gen, prov);
        }

        private boolean hidden(Object bean, SerializerProvider prov) {
            return prov.getAttribute(ColumnScopeSpike.ATTRIBUTE_KEY) instanceof ColumnScopeSpike spike
                    && spike.isHidden(bean.getClass(), fieldName);
        }
    }
}
