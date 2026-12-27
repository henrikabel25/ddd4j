package com.ddd4j.web;

import com.ddd4j.domain.datasource.Query;
import com.ddd4j.domain.datasource.Command;
import com.ddd4j.application.service.user.SysUserPostApplicationService;
import com.ddd4j.application.service.user.SysUserPostQueryService;
import com.ddd4j.application.service.user.dto.SysUserPostPageQuery;
import com.ddd4j.domain.util.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Mono;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/sys/userPost")
@RequiredArgsConstructor
public class SysUserPostController {

    private final SysUserPostApplicationService sysUserPostApplicationService;

    private final SysUserPostQueryService sysUserPostQueryService;

    @GetMapping
    @Query
    public Mono<ApiResponse> list(@RequestParam Long userId) {
        return ApiResponse.ok(sysUserPostQueryService.listByUserId(userId));
    }

    @PostMapping("/index")
    @Query
    public Mono<ApiResponse> index(@RequestBody @Validated Mono<SysUserPostPageQuery> query) {
        return ApiResponse.validated(query, sysUserPostQueryService::index);
    }

    @PostMapping("/recycle")
    @Query
    public Mono<ApiResponse> recycle(@RequestBody @Validated Mono<SysUserPostPageQuery> query) {
        return ApiResponse.validated(query, sysUserPostQueryService::recycle);
    }

    @PostMapping("/batch")
    @Command
    public Mono<ApiResponse> batchSave(@RequestBody Map<String, Object> body) {
        Long userId = Long.valueOf(body.get("userId").toString());
        List<?> rawPostIds = (List<?>) body.get("postIds");
        List<Long> postIds = rawPostIds == null ? List.of()
                : rawPostIds.stream().map(o -> Long.valueOf(o.toString())).toList();
        return ApiResponse.ok(sysUserPostApplicationService.batchSave(userId, postIds));
    }
}
