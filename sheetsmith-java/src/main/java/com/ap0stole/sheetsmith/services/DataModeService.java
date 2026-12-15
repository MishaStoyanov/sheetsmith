package com.ap0stole.sheetsmith.services;

import com.ap0stole.sheetsmith.domain.dto.DataModeDto;
import com.ap0stole.sheetsmith.domain.entity.DataAccessSettingsEntity;
import com.ap0stole.sheetsmith.domain.enums.DataMode;
import com.ap0stole.sheetsmith.repository.DataAccessSettingsRepository;
import com.ap0stole.sheetsmith.services.excel.query.PersonalData;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

/** How much document data this instance gives the model. Read on every turn, so a change holds at once. */
@Slf4j
@Service
@RequiredArgsConstructor
public class DataModeService {

    private static final int REMEMBERED = 64;

    private final DataAccessSettingsRepository repository;
    private final LlmSettingsService llm;

    /** By file: a revision never changes once written, so what was found in it stays true. */
    private final Map<Path, List<PersonalData.Found>> found = Collections.synchronizedMap(
            new LinkedHashMap<>(16, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<Path, List<PersonalData.Found>> eldest) {
                    return size() > REMEMBERED;
                }
            });

    public DataMode current() {
        return row().getDataMode();
    }

    public DataModeDto settings() {
        return new DataModeDto(row().getDataMode(), row().isHidePersonalData());
    }

    /**
     * When the model was last allowed less, if it ever was. Going over to a cloud model counts: what
     * a local one was told about people stays in the conversation.
     */
    public Optional<LocalDateTime> narrowedAt() {
        return Stream.of(Optional.ofNullable(row().getNarrowedAt()),
                        hidesPersonalData() ? llm.changedAt() : Optional.<LocalDateTime>empty())
                .flatMap(Optional::stream).max(LocalDateTime::compareTo);
    }

    /** A local model keeps everything on this machine, so there is nothing to keep from it. */
    public boolean hidesPersonalData() {
        return hidesPersonalDataOutside() && "CLOUD".equals(llm.active().providerMode());
    }

    /** The same for a model that is not ours, which may be anywhere. */
    public boolean hidesPersonalDataOutside() {
        return row().isHidePersonalData();
    }

    public List<PersonalData.Found> personalData(Path file) {
        List<PersonalData.Found> known = found.get(file);
        if (known == null) {
            try (InputStream in = Files.newInputStream(file); XSSFWorkbook workbook = new XSSFWorkbook(in)) {
                known = PersonalData.in(workbook);
            } catch (IOException e) {
                // Not knowing is not the same as there being none.
                throw new UncheckedIOException("Could not check the document for personal data", e);
            }
            found.put(file, known);
        }
        return known;
    }

    @Transactional
    public DataModeDto update(DataModeDto wanted) {
        DataAccessSettingsEntity settings = row();
        if (wanted.mode().ordinal() > settings.getDataMode().ordinal()
                || (wanted.hidePersonalData() && !settings.isHidePersonalData())) {
            settings.setNarrowedAt(LocalDateTime.now(ZoneId.systemDefault()));
        }
        settings.setDataMode(wanted.mode());
        settings.setHidePersonalData(wanted.hidePersonalData());
        repository.save(settings);
        log.info("The model may now be given: {}, personal data kept from cloud models: {}",
                wanted.mode(), wanted.hidePersonalData());
        return wanted;
    }

    private DataAccessSettingsEntity row() {
        return repository.findById(DataAccessSettingsEntity.GLOBAL_ID).orElseGet(DataAccessSettingsEntity::new);
    }
}
