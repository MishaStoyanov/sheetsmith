package com.ap0stole.sheetsmith.services;

import com.ap0stole.sheetsmith.domain.dto.DataModeDto;
import com.ap0stole.sheetsmith.domain.dto.LlmSettingsDto;
import java.time.LocalDateTime;
import com.ap0stole.sheetsmith.domain.entity.DataAccessSettingsEntity;
import com.ap0stole.sheetsmith.domain.enums.DataMode;
import com.ap0stole.sheetsmith.repository.DataAccessSettingsRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class DataModeServiceTest {

    @Test
    @DisplayName("allowing less cuts the old conversation off; allowing more does not move the cut")
    void onlyNarrowingIsRemembered() {
        var row = new DataAccessSettingsEntity();
        var repository = mock(DataAccessSettingsRepository.class);
        when(repository.findById(DataAccessSettingsEntity.GLOBAL_ID)).thenReturn(Optional.of(row));
        var llm = mock(LlmSettingsService.class);
        when(llm.active()).thenReturn(provider("LOCAL"));
        var service = new DataModeService(repository, llm);

        service.update(new DataModeDto(DataMode.FULL, true));
        assertThat(service.narrowedAt()).isEmpty();

        service.update(new DataModeDto(DataMode.STRUCTURE, true));
        var cut = service.narrowedAt();
        assertThat(cut).isPresent();

        service.update(new DataModeDto(DataMode.TOTALS, true));
        assertThat(service.current()).isEqualTo(DataMode.TOTALS);
        assertThat(service.narrowedAt()).isEqualTo(cut);
    }

    @Test
    @DisplayName("personal data is kept from a cloud model, and what a local one was told is cut off")
    void cloudOnly() {
        var row = new DataAccessSettingsEntity();
        var repository = mock(DataAccessSettingsRepository.class);
        when(repository.findById(DataAccessSettingsEntity.GLOBAL_ID)).thenReturn(Optional.of(row));
        var llm = mock(LlmSettingsService.class);
        var switched = LocalDateTime.of(2026, 1, 1, 12, 0);
        when(llm.changedAt()).thenReturn(Optional.of(switched));
        var service = new DataModeService(repository, llm);

        when(llm.active()).thenReturn(provider("LOCAL"));
        assertThat(service.hidesPersonalData()).isFalse();
        assertThat(service.narrowedAt()).isEmpty();

        when(llm.active()).thenReturn(provider("CLOUD"));
        assertThat(service.hidesPersonalData()).isTrue();
        assertThat(service.narrowedAt()).contains(switched);

        service.update(new DataModeDto(DataMode.FULL, false));
        assertThat(service.hidesPersonalData()).isFalse();
    }

    private static LlmSettingsDto provider(String mode) {
        return new LlmSettingsDto(mode, null, null);
    }
}
