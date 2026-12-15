package com.ap0stole.sheetsmith.services;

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
        var service = new DataModeService(repository);

        service.update(DataMode.FULL);
        assertThat(service.narrowedAt()).isEmpty();

        service.update(DataMode.STRUCTURE);
        var cut = service.narrowedAt();
        assertThat(cut).isPresent();

        service.update(DataMode.TOTALS);
        assertThat(service.current()).isEqualTo(DataMode.TOTALS);
        assertThat(service.narrowedAt()).isEqualTo(cut);
    }
}
