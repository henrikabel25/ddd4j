package com.ddd4j.domain.util;

import com.ddd4j.infrastructure.persistence.entity.SysUserEntity;
import com.feiniaojin.ddd.segmentid.facade.IdGen;
import com.feiniaojin.ddd.segmentid.support.IdFiller;
import org.junit.jupiter.api.Test;
import org.springframework.data.relational.core.sql.SqlIdentifier;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class IdGeneratorTest {

    private static final SqlIdentifier SYS_USER_TABLE = SqlIdentifier.unquoted("sys_user");

    @Test
    void shouldFillMissingGeneratedIdBeforeConvert() {
        AtomicLong sequence = new AtomicLong(100L);
        IdGenerator idGenerator = new IdGenerator(new IdFiller(new StubIdGen(sequence)));
        SysUserEntity entity = new SysUserEntity();

        StepVerifier.create(idGenerator.onBeforeConvert(entity, SYS_USER_TABLE))
                .expectNext(entity)
                .verifyComplete();

        assertEquals(101L, entity.getId());
        assertNull(entity.getCreateBy());
        assertNull(entity.getUpdateBy());
    }

    @Test
    void shouldKeepExistingGeneratedIdBeforeConvert() {
        AtomicLong sequence = new AtomicLong(100L);
        IdGenerator idGenerator = new IdGenerator(new IdFiller(new StubIdGen(sequence)));
        SysUserEntity entity = new SysUserEntity();
        entity.setId(999L);

        StepVerifier.create(idGenerator.onBeforeConvert(entity, SYS_USER_TABLE))
                .expectNext(entity)
                .verifyComplete();

        assertEquals(999L, entity.getId());
        assertEquals(100L, sequence.get());
    }

    private static final class StubIdGen implements IdGen {

        private final AtomicLong sequence;

        private StubIdGen(AtomicLong sequence) {
            this.sequence = sequence;
        }

        @Override
        public long nextId(String bizTag) {
            return sequence.incrementAndGet();
        }

        @Override
        public Mono<Long> nextIdReactive(String bizTag) {
            return Mono.fromSupplier(sequence::incrementAndGet);
        }
    }
}
