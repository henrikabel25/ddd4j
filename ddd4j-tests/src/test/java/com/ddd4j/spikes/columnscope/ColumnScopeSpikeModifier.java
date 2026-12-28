package com.ddd4j.spikes.columnscope;

import tools.jackson.core.JsonGenerator;
import tools.jackson.databind.BeanDescription;
import tools.jackson.databind.SerializationConfig;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.ser.BeanPropertyWriter;
import tools.jackson.databind.ser.ValueSerializerModifier;

import java.util.ArrayList;
import java.util.List;

class ColumnScopeSpikeModifier extends ValueSerializerModifier {

    @Override
    public List<BeanPropertyWriter> changeProperties(SerializationConfig config, BeanDescription.Supplier beanDesc,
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
        public void serializeAsProperty(Object bean, JsonGenerator gen, SerializationContext prov) throws Exception {
            if (hidden(bean, prov)) {
                return;
            }
            super.serializeAsProperty(bean, gen, prov);
        }

        private boolean hidden(Object bean, SerializationContext prov) {
            return prov.getAttribute(ColumnScopeSpike.ATTRIBUTE_KEY) instanceof ColumnScopeSpike spike
                    && spike.isHidden(bean.getClass(), fieldName);
        }
    }
}
