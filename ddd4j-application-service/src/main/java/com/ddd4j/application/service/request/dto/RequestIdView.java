package com.ddd4j.application.service.request.dto;

import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

@Data
public class RequestIdView implements Serializable {

    @JsonSerialize(using = ToStringSerializer.class)
    private Long requestId;

    private String usedApi;

    private Long repeatCount;

    private String createBy;

    private LocalDateTime createTime;
}
