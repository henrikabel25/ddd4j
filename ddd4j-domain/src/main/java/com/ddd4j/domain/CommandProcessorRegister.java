package com.ddd4j.domain;

import com.ddd4j.domain.event.EventSourcingException;
import com.ddd4j.domain.util.ErrorCode;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class CommandProcessorRegister {

    private static final Map<Class<?>, CommandProcessor<?, ?>> map = new ConcurrentHashMap<>();

    @SuppressWarnings("unchecked")
    public static <E extends AbstractCommand, T extends AbstractDomainMask> CommandProcessor<T, E> mappingCommandProcessor(E command) {
        CommandProcessor<T, E> processor = (CommandProcessor<T, E>) map.get(command.getClass());
        if (processor == null) {
            throw new EventSourcingException(ErrorCode.COMMAND_PROCESSOR_NOT_FOUND,
                    command.getClass().getSimpleName());
        }
        return processor;
    }

    public static <E extends AbstractCommand> void registerCommandProcessor(
            Class<E> clazz,
            CommandProcessor<?, E> commandProcessor) {
        map.put(clazz, commandProcessor);
    }
}
