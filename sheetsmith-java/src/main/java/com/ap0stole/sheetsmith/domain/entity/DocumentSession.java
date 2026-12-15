package com.ap0stole.sheetsmith.domain.entity;

import com.ap0stole.sheetsmith.domain.enums.DataMode;
import com.ap0stole.sheetsmith.services.excel.access.AccessPolicy;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.ZoneId;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * A conversation bound to one working copy of an uploaded workbook.
 * <p>
 * The chat never touches the file the user gave us: every session gets its own directory of
 * revisions ({@code rev-0.xlsx}, {@code rev-1.xlsx}, …), so any edit can be undone and the
 * original stays intact.
 */
@Entity
@Table(name = "document_sessions")
@Getter
@Setter
@NoArgsConstructor
public class DocumentSession {

    @Id
    private String id;

    @Column(nullable = false)
    private LocalDateTime createdAt;

    @Column(nullable = false)
    private LocalDateTime lastActivityAt;

    @Column(nullable = false)
    private String originalFilename;

    /** Directory holding every revision of this session's working copy. */
    @Column(nullable = false)
    private String directory;

    /** Highest revision written so far; also the one currently shown to the user. */
    @Column(nullable = false)
    private int currentRevision;

    /**
     * Who opened the document. Chat had no owner at all before this, so "who spent that" was
     * unanswerable for every turn — and unlike a job, a session is always opened on the request
     * thread, so the caller is simply readable at the moment it is created.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id")
    private User user;

    /** How much of the cell data the model may be given. */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private DataMode dataMode = DataMode.FULL;

    @Convert(converter = HiddenColumnsConverter.class)
    @Column(columnDefinition = "TEXT")
    private List<AccessPolicy.HiddenColumn> hiddenColumns = List.of();

    /** Answers given before this may repeat what has been hidden since, so they are not replayed. */
    private LocalDateTime accessChangedAt;

    public AccessPolicy accessPolicy() {
        return new AccessPolicy(dataMode, hiddenColumns);
    }

    public static DocumentSession create(String originalFilename, String directory) {
        DocumentSession session = new DocumentSession();
        session.id = UUID.randomUUID().toString();
        session.createdAt = LocalDateTime.now(ZoneId.systemDefault());
        session.lastActivityAt = session.createdAt;
        session.originalFilename = originalFilename;
        session.directory = directory;
        session.currentRevision = 0;
        return session;
    }

    public void touch() {
        this.lastActivityAt = LocalDateTime.now(ZoneId.systemDefault());
    }
}
