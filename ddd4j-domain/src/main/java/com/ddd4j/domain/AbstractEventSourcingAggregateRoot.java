package com.ddd4j.domain;

import com.ddd4j.domain.event.EventSourcingException;
import com.ddd4j.domain.util.ErrorCode;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public abstract class AbstractEventSourcingAggregateRoot extends AbstractAggregateRoot {

    private static final Map<Class<?>, Map<Class<?>, Method>> APPLY_METHODS = new ConcurrentHashMap<>();

    private Long sequenceNo = 0L;

    public Long getSequenceNo() {
        return sequenceNo;
    }

    public Long nextSequenceNo() {
        return (sequenceNo == null ? 0L : sequenceNo) + 1;
    }

    public void apply(DomainEvent domainEvent) {
        invokeApply(domainEvent);
        if (domainEvent.getSequenceNo() != null && domainEvent.getSequenceNo() > sequenceNo) {
            this.sequenceNo = domainEvent.getSequenceNo();
        }
        registerDomainEvents(domainEvent);
    }

    public void rebuild(List<DomainEvent> events) {
        if (events == null || events.isEmpty()) {
            clearDomainEvents();
            return;
        }
        List<DomainEvent> ordered = events.stream()
                .sorted(Comparator.comparing(DomainEvent::getSequenceNo,
                        Comparator.nullsFirst(Long::compareTo)))
                .toList();
        for (DomainEvent domainEvent : ordered) {
            invokeApply(domainEvent);
            if (domainEvent.getSequenceNo() != null && domainEvent.getSequenceNo() > sequenceNo) {
                this.sequenceNo = domainEvent.getSequenceNo();
            }
        }
        clearDomainEvents();
    }

    private void invokeApply(DomainEvent domainEvent) {
        Map<Class<?>, Method> methods = APPLY_METHODS.computeIfAbsent(getClass(), this::scanApplyMethods);
        Method method = methods.get(domainEvent.getClass());
        if (method == null) {
            throw new EventSourcingException(ErrorCode.EVENT_APPLY_HANDLER_NOT_FOUND,
                    domainEvent.getClass().getSimpleName(), getClass().getSimpleName());
        }
        try {
            method.invoke(this, domainEvent);
        } catch (InvocationTargetException e) {
            Throwable cause = e.getTargetException();
            if (cause instanceof RuntimeException runtimeException) {
                throw runtimeException;
            }
            if (cause instanceof Error error) {
                throw error;
            }
            throw new EventSourcingException(ErrorCode.EVENT_APPLY_FAILED,
                    domainEvent.getClass().getSimpleName(), getClass().getSimpleName(), cause.getMessage());
        } catch (ReflectiveOperationException e) {
            throw new EventSourcingException(ErrorCode.EVENT_APPLY_FAILED,
                    domainEvent.getClass().getSimpleName(), getClass().getSimpleName(), e.getMessage());
        }
    }

    private Map<Class<?>, Method> scanApplyMethods(Class<?> aggregateClass) {
        Map<Class<?>, Method> methods = new HashMap<>();
        for (Method method : aggregateClass.getMethods()) {
            if (!"apply".equals(method.getName()) || method.getParameterCount() != 1) {
                continue;
            }
            Class<?> parameterType = method.getParameterTypes()[0];
            if (!DomainEvent.class.isAssignableFrom(parameterType) || parameterType == DomainEvent.class) {
                continue;
            }
            method.setAccessible(true);
            methods.put(parameterType, method);
        }
        return methods;
    }
}
