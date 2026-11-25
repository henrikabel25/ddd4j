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

/**
 * 列权限的<b>序列化层生效点</b>（F3 / 任务表序号 6，读侧四处生效之①）：
 * 一次注册、全局生效，覆盖分页 items、旁路接口的裸 List、嵌套树子节点、生成模块的返回体
 * ——旧 {@code ColumnResponseFilter} 的 22 处 QueryService 调用点因此整类作废。
 *
 * <h2>两件事</h2>
 * <ol>
 *   <li><b>按运行时类跳字段</b>：{@link BeanSerializerModifier#changeProperties} 给每个属性包一层写手，
 *       写之前从 {@code SerializerProvider#getAttribute} 取本次请求的 {@link ColumnScope}，
 *       命中就<b>直接 return，一个字节都不写</b>。取不到作用域（内部 {@code convertValue}、
 *       没走过滤器链的接口）= 原样输出，这是打样 §3.7 实测过的那条：屏蔽只认请求作用域上的属性。</li>
 *   <li><b>分页信封的 {@code all}/{@code visibleFields}</b>：{@link ScopedPageResponseSerializer} 按同一份作用域
 *       现算这两个字段（{@code visibleFields} = 该类字段全集 − 屏蔽集，全集来自 {@link ScanBaseline}）。
 *       键序与语义与改造前逐字节一致，前端 29 个页面不用动（v1 D12）。</li>
 * </ol>
 *
 * <h2>为什么屏蔽必须"整段跳过"而不是写 null</h2>
 * 打样实测：先写字段名再跳值会让下一个属性的 {@code writeFieldName} 记账炸掉；2.19 的
 * {@code serializeAsField} 里没有 assignedIndex 那套，直接 return 是安全的（集合与嵌套都验过）。
 */
@Configuration
@RequiredArgsConstructor
public class ColumnScopeJacksonSupport {

    private final ScanBaseline scanBaseline;

    /**
     * customizer 内不可注入 ObjectMapper：ObjectMapper 正是由这些 customizer 构建的，注入会成环。
     */
    @Bean
    public Jackson2ObjectMapperBuilderCustomizer columnScopeJacksonCustomizer() {
        return builder -> {
            SimpleModule module = new SimpleModule("column-scope");
            module.addSerializer(ColumnScopedPageResponse.class, new ScopedPageResponseSerializer(scanBaseline));
            module.setSerializerModifier(new HiddenFieldSerializerModifier());
            // modulesToInstall 而非 modules：后者是"整份替换"，会把 Boot 自己装的 JSR310 等模块一起丢掉
            builder.modulesToInstall(module);
        };
    }

    /**
     * 每个 bean 属性包一层：写之前查作用域，命中屏蔽集就整段跳过。
     */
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

    /**
     * 分页信封：{@code items/total/pageNum/pageSize/all/visibleFields} 六个键，顺序与改造前一致。
     * <p>{@code items} 交给 Jackson 递归写（属性上带着同一份作用域，逐类逐字段判定），
     * 本类只负责信封那两个权限位。
     */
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

        /**
         * 本次响应涉及哪份数据：取第一条非空 item 的运行时类；0 行时退回作用域里那一份（回收站翻页就是这条）。
         */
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

        /**
         * {@code visibleFields} = 该类字段全集 − 屏蔽集（全集来自 {@link ScanBaseline}，不另起一份反射）。
         * 结构字段永不在屏蔽集里（保存时 1971 拒过），所以它们天然留在可见集内，与改造前 D6 硬豁免同效。
         */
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
