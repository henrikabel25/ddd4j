package com.ddd4j.domain.user;

import com.ddd4j.domain.DomainRepository;
import reactor.core.publisher.Mono;


public interface SysUserDomainRepository extends DomainRepository<UserId, SysUserDomain> {
}
