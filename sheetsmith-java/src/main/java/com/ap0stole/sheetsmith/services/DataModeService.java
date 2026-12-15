package com.ap0stole.sheetsmith.services;

import com.ap0stole.sheetsmith.domain.entity.DataAccessSettingsEntity;
import com.ap0stole.sheetsmith.domain.enums.DataMode;
import com.ap0stole.sheetsmith.repository.DataAccessSettingsRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Optional;

/** How much document data this instance gives the model. Read on every turn, so a change holds at once. */
@Slf4j
@Service
@RequiredArgsConstructor
public class DataModeService {

    private final DataAccessSettingsRepository repository;

    public DataMode current() {
        return row().map(DataAccessSettingsEntity::getDataMode).orElse(DataMode.FULL);
    }

    /** When less was last allowed, if it ever was. Stamped with the clock chat messages use. */
    public Optional<LocalDateTime> narrowedAt() {
        return row().map(DataAccessSettingsEntity::getNarrowedAt);
    }

    @Transactional
    public DataMode update(DataMode mode) {
        DataAccessSettingsEntity settings = row().orElseGet(DataAccessSettingsEntity::new);
        if (mode.ordinal() > settings.getDataMode().ordinal()) {
            settings.setNarrowedAt(LocalDateTime.now(ZoneId.systemDefault()));
        }
        settings.setDataMode(mode);
        repository.save(settings);
        log.info("The model may now be given: {}", mode);
        return mode;
    }

    private Optional<DataAccessSettingsEntity> row() {
        return repository.findById(DataAccessSettingsEntity.GLOBAL_ID);
    }
}
