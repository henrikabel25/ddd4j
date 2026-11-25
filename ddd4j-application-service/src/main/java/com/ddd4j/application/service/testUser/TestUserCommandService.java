package com.ddd4j.application.service.testUser;

import com.ddd4j.application.service.testUser.dto.TestUserCommand;
import com.ddd4j.domain.testUser.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;

import java.util.List;

@Service
@RequiredArgsConstructor
public class TestUserCommandService {

    private final TestUserDomainRepository testUserDomainRepository;

    private final TestUserDomainFactory testUserDomainFactory;

    private final DeleteTestUserDomainService deleteTestUserDomainService;

    private final RestoreTestUserDomainService restoreTestUserDomainService;

    private final WipeTestUserDomainService wipeTestUserDomainService;

    public Mono<Long> create(TestUserCommand command) {
        TestUserInfo testUserInfo = new TestUserInfo(command.getUsername());
        TestUserColumn testUserColumn = new TestUserColumn(command.getColumnName(), command.getColumnCode(), command.getColumnType(), command.getColumnComment(), command.getColumnLength());
        TestUserExtendInfo testUserExtendInfo = new TestUserExtendInfo(command.getIsVisible(), command.getAmount(), command.getSortOrder(), command.getDefaultValue(), command.getIsRequired(), command.getColumnScale(), command.getColumnPrecision());

        TestUserDomain domain = testUserDomainFactory.newInstance(testUserInfo, testUserColumn, testUserExtendInfo);
        domain.create();
        return testUserDomainRepository.save(domain);
    }

    public Mono<Void> update(TestUserCommand command) {
        TestUserInfo testUserInfo = new TestUserInfo(command.getUsername());
        TestUserColumn testUserColumn = new TestUserColumn(command.getColumnName(), command.getColumnCode(), command.getColumnType(), command.getColumnComment(), command.getColumnLength());
        TestUserExtendInfo testUserExtendInfo = new TestUserExtendInfo(command.getIsVisible(), command.getAmount(), command.getSortOrder(), command.getDefaultValue(), command.getIsRequired(), command.getColumnScale(), command.getColumnPrecision());

        return testUserDomainRepository.load(new TestUserId(command.getId()))
                .flatMap(domain -> {
                    domain.update(testUserInfo, testUserColumn, testUserExtendInfo);
                    return testUserDomainRepository.save(domain);
                }).then();
    }

    public Mono<Void> delete(List<Long> ids) {
        return deleteTestUserDomainService.deleteByIds(ids);
    }

    public Mono<Void> restore(List<Long> ids) {
        return restoreTestUserDomainService.restoreByIds(ids);
    }

    public Mono<Void> wipe(List<Long> ids) {
        return wipeTestUserDomainService.wipeByIds(ids);
    }
}
