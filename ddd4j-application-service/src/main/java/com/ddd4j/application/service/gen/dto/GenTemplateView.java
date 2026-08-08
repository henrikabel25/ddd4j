package com.ddd4j.application.service.gen.dto;

import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import lombok.Data;

import java.io.Serializable;

@Data
public class GenTemplateView implements Serializable {

    @JsonSerialize(using = ToStringSerializer.class)
    private Long id;

    private String templateName;

    private String templateContent;
}
