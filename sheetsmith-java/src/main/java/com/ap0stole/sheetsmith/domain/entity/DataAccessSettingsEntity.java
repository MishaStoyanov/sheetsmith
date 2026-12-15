package com.ap0stole.sheetsmith.domain.entity;

import com.ap0stole.sheetsmith.domain.enums.DataMode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/** The one row saying how much document data this instance gives the model. */
@Entity
@Table(name = "data_access_settings")
@Getter
@Setter
@NoArgsConstructor
public class DataAccessSettingsEntity {

    public static final short GLOBAL_ID = 1;

    @Id
    private Short id = GLOBAL_ID;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private DataMode dataMode = DataMode.FULL;

    private LocalDateTime narrowedAt;

    /** Keeps columns that look personal from a cloud model. */
    @Column(nullable = false)
    private boolean hidePersonalData = true;
}
