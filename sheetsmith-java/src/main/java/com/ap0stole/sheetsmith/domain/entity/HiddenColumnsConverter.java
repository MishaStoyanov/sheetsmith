package com.ap0stole.sheetsmith.domain.entity;

import com.ap0stole.sheetsmith.services.excel.access.AccessPolicy.HiddenColumn;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;

/** Kept as JSON. Text that cannot be read fails the load rather than opening the columns it named. */
@Converter
public class HiddenColumnsConverter implements AttributeConverter<List<HiddenColumn>, String> {

    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    @Override
    public String convertToDatabaseColumn(List<HiddenColumn> columns) {
        return columns == null || columns.isEmpty() ? null : MAPPER.writeValueAsString(columns);
    }

    @Override
    public List<HiddenColumn> convertToEntityAttribute(String json) {
        return json == null ? List.of() : MAPPER.readValue(json, new TypeReference<>() {
        });
    }
}
