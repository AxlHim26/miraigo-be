package com.example.japanweb.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** One award of experience points. The reference key makes every award happen at most once. */
@Getter
@Setter
@Entity
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Table(name = "xp_events",
        uniqueConstraints = @UniqueConstraint(columnNames = {"user_id", "ref_key"}),
        indexes = @Index(name = "idx_xp_user_day", columnList = "user_id, awarded_on, source"))
public class XpEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(nullable = false, length = 30)
    private String source;

    @Column(name = "ref_key", nullable = false, length = 100)
    private String refKey;

    @Column(nullable = false)
    private int amount;

    /** The learner's local day, so "today" does not depend on the server's time zone. */
    @Column(name = "awarded_on", nullable = false)
    private LocalDate awardedOn;

    @Column(name = "created_at", nullable = false)
    @Builder.Default
    private LocalDateTime createdAt = LocalDateTime.now();
}
