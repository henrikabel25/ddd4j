package com.ddd4j.infrastructure.persistence.r2dbc;

import com.ddd4j.infrastructure.persistence.entity.WriteLookupIndexEntity;
import org.springframework.data.r2dbc.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.repository.reactive.ReactiveCrudRepository;
import reactor.core.publisher.Flux;

public interface WriteLookupIndexRepository extends ReactiveCrudRepository<WriteLookupIndexEntity, Long> {

    @Query("select distinct entity_id from write_lookup_index "
            + "where entity_type = :entityType and lookup_type = :lookupType "
            + "and lookup_key = :lookupKey and entity_id > 0 order by entity_id asc")
    Flux<Long> findCandidateEntityIds(@Param("entityType") String entityType,
                                      @Param("lookupType") String lookupType,
                                      @Param("lookupKey") String lookupKey);
}
