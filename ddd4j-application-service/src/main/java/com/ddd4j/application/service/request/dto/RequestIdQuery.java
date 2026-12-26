package com.ddd4j.application.service.request.dto;

import lombok.Data;

import java.io.Serializable;
import java.time.LocalDate;

@Data
public class RequestIdQuery implements Serializable {

    private Long requestId;

    private String createBy;

    private LocalDate createTime;

    private Integer pageNum;

    private Integer pageSize;
}
