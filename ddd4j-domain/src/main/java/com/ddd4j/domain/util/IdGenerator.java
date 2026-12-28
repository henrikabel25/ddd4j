package com.ddd4j.domain.util;

import com.ddd4j.domain.auth.AuthUser;
import com.ddd4j.domain.auth.ReactiveSecurityUtils;
import com.feiniaojin.ddd.segmentid.annotation.GeneratedId;
import com.feiniaojin.ddd.segmentid.support.IdFiller;
import org.springframework.data.annotation.CreatedBy;
import org.springframework.data.annotation.LastModifiedBy;
import org.springframework.data.r2dbc.mapping.event.BeforeConvertCallback;
import org.springframework.data.relational.core.sql.SqlIdentifier;
import org.springframework.lang.NonNull;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

@Component
public class IdGenerator implements BeforeConvertCallback<Object> {

    private static final ConcurrentMap<Class<?>, EntityMetadata> METADATA_CACHE = new ConcurrentHashMap<>();

    private final IdFiller idFiller;

    public IdGenerator(IdFiller idFiller) {
        this.idFiller = Objects.requireNonNull(idFiller, "idFiller must not be null");
    }

    @Override
    public @NonNull Mono<Object> onBeforeConvert(@NonNull Object entity, @NonNull SqlIdentifier table) {
        EntityMetadata metadata = METADATA_CACHE.computeIfAbsent(entity.getClass(), IdGenerator::scanMetadata);
        if (!metadata.hasGeneratedId()) {
            return Mono.just(entity);
        }
        boolean isNew = metadata.needsGeneratedId(entity);
        return idFiller.fillReactive(entity)
                .flatMap(filled -> setAuditFields(filled, metadata, isNew));
    }

    private Mono<Object> setAuditFields(Object entity, EntityMetadata metadata, boolean isNew) {
        if (metadata.createdByField() == null && metadata.lastModifiedByField() == null) {
            return Mono.just(entity);
        }
        return ReactiveSecurityUtils.getCurrentUser()
                .map(AuthUser::getUsername)
                .defaultIfEmpty("system")
                .flatMap(username -> {
                    try {
                        if (isNew && metadata.createdByField() != null) {
                            metadata.createdByField().set(entity, username);
                        }
                        if (metadata.lastModifiedByField() != null) {
                            metadata.lastModifiedByField().set(entity, username);
                        }
                        return Mono.just(entity);
                    } catch (IllegalAccessException e) {
                        return Mono.error(new RuntimeException("Failed to set audit fields", e));
                    }
                })
                .onErrorResume(e -> Mono.just(entity));
    }

    private static EntityMetadata scanMetadata(Class<?> entityType) {
        List<Field> idFields = new ArrayList<>();
        Field createdByField = null;
        Field lastModifiedByField = null;
        for (Class<?> current = entityType; current != null && current != Object.class; current = current.getSuperclass()) {
            for (Field field : current.getDeclaredFields()) {
                if (field.isAnnotationPresent(GeneratedId.class)) {
                    field.setAccessible(true);
                    idFields.add(field);
                }
                if (createdByField == null && field.isAnnotationPresent(CreatedBy.class)) {
                    field.setAccessible(true);
                    createdByField = field;
                }
                if (lastModifiedByField == null && field.isAnnotationPresent(LastModifiedBy.class)) {
                    field.setAccessible(true);
                    lastModifiedByField = field;
                }
            }
        }
        return new EntityMetadata(List.copyOf(idFields), createdByField, lastModifiedByField);
    }

    private record EntityMetadata(List<Field> idFields, Field createdByField, Field lastModifiedByField) {

        boolean hasGeneratedId() {
            return !idFields.isEmpty();
        }

        boolean needsGeneratedId(Object entity) {
            for (Field field : idFields) {
                try {
                    if (field.getType() == long.class) {
                        if (field.getLong(entity) == 0L) {
                            return true;
                        }
                    } else if (field.get(entity) == null) {
                        return true;
                    }
                } catch (IllegalAccessException e) {
                    throw new IllegalStateException("Failed to read generated ID field: " + field.getName(), e);
                }
            }
            return false;
        }
    }
}
