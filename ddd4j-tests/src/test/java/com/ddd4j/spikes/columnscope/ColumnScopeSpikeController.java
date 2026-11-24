package com.ddd4j.spikes.columnscope;

import com.ddd4j.domain.util.ApiResponse;
import com.ddd4j.spikes.columnscope.ColumnScopeSpikeFixtures.SpikeCustomer;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;

import java.util.List;

import static com.ddd4j.spikes.columnscope.ColumnScopeSpikeFixtures.customer;

/** 打样接口：分别走"直接返回"和"返回 Mono"两条写出路径，都套着 ApiResponse + 分页。 */
@RestController
@RequestMapping("/spike/column-scope")
public class ColumnScopeSpikeController {

    @GetMapping("/plain")
    public ApiResponse plain() {
        return ApiResponse.page(List.of(customer(), customer()), 2, 1, 10);
    }

    @GetMapping("/mono")
    public Mono<ApiResponse> mono() {
        return Mono.just(ApiResponse.page(List.of(customer()), 1, 1, 10));
    }

    @GetMapping("/other-class")
    public ApiResponse otherClass() {
        return ApiResponse.success(customer());
    }
}
