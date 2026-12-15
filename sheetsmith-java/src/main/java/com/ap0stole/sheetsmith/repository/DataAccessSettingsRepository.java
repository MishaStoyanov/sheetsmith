package com.ap0stole.sheetsmith.repository;

import com.ap0stole.sheetsmith.domain.entity.DataAccessSettingsEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DataAccessSettingsRepository extends JpaRepository<DataAccessSettingsEntity, Short> {
}
