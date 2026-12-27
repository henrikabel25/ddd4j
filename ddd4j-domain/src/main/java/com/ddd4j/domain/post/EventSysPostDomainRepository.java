package com.ddd4j.domain.post;

import com.ddd4j.domain.DomainRepository;
import reactor.core.publisher.Mono;


public interface EventSysPostDomainRepository extends DomainRepository<PostId, SysPostDomain> {
}
