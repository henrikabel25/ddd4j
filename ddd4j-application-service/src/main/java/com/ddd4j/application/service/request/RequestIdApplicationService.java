package com.ddd4j.application.service.request;

import com.ddd4j.domain.CommandProcessor;
import com.ddd4j.domain.CommandProcessorRegister;
import com.ddd4j.domain.DomainEvent;
import com.ddd4j.domain.auth.ReactiveSecurityUtils;
import com.ddd4j.domain.request.RequestId;
import com.ddd4j.domain.request.RequestIdDomain;
import com.ddd4j.domain.request.RequestIdDomainRepository;
import com.ddd4j.domain.request.commands.RequestIdRepeatCommand;
import com.ddd4j.domain.request.commands.RequestIdUseCommand;
import com.ddd4j.domain.request.exception.RequestIdDuplicateException;
import com.ddd4j.domain.request.exception.RequestIdNullException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.ReactiveTransactionManager;
import org.springframework.transaction.reactive.TransactionalOperator;
import reactor.core.publisher.Mono;
import java.time.LocalDateTime;
import java.util.List;
import java.util.function.Supplier;

@Service
@RequiredArgsConstructor
public class RequestIdApplicationService {

    private final RequestIdDomainRepository requestIdDomainRepository;

    private final ReactiveTransactionManager transactionManager;

    public <T> Mono<T> execute(Long requestId, String apiPath, Supplier<Mono<T>> action) {
        if (requestId == null) {
            return Mono.error(new RequestIdNullException());
        }
        return requestIdDomainRepository.load(new RequestId(requestId))
                .<T>flatMap(existing -> repeatRequest(existing, requestId, apiPath))
                .switchIfEmpty(Mono.defer(() -> useFirstTime(requestId, apiPath, action)));
    }

    private <T> Mono<T> repeatRequest(RequestIdDomain existing, Long requestId, String apiPath) {
        RequestIdRepeatCommand repeatCommand = new RequestIdRepeatCommand();
        repeatCommand.setEntityId(requestId);
        repeatCommand.setRequestId(requestId);
        repeatCommand.setAttemptedApi(apiPath);

        CommandProcessor<RequestIdDomain, RequestIdRepeatCommand> processor =
                CommandProcessorRegister.mappingCommandProcessor(repeatCommand);
        List<DomainEvent> events = processor.process(existing, repeatCommand);
        for (DomainEvent event : events) {
            existing.apply(event);
        }
        String usedApi = existing.getUsedApi();
        return transactionalOperator()
                .transactional(requestIdDomainRepository.save(existing))
                .then(Mono.error(new RequestIdDuplicateException(usedApi)));
    }

    private <T> Mono<T> useFirstTime(Long requestId, String apiPath, Supplier<Mono<T>> action) {
        return ReactiveSecurityUtils.getCurrentUsername().flatMap(username -> {
            LocalDateTime now = LocalDateTime.now();
            RequestIdDomain requestDomain = new RequestIdDomain();
            RequestIdUseCommand useCommand = new RequestIdUseCommand();
            useCommand.setEntityId(requestId);
            useCommand.setRequestId(requestId);
            useCommand.setUsedApi(apiPath);
            useCommand.setCreateBy(username);
            useCommand.setCreateTime(now);
            CommandProcessor<RequestIdDomain, RequestIdUseCommand> processor =
                    CommandProcessorRegister.mappingCommandProcessor(useCommand);
            List<DomainEvent> events = processor.process(requestDomain, useCommand);
            for (DomainEvent event : events) {
                requestDomain.apply(event);
            }
            return transactionalOperator()
                    .transactional(requestIdDomainRepository.save(requestDomain)
                            .then(Mono.defer(action)));
        });
    }

    private TransactionalOperator transactionalOperator() {
        return TransactionalOperator.create(transactionManager);
    }
}
