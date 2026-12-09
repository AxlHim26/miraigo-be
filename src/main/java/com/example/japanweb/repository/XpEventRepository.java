package com.example.japanweb.repository;

import com.example.japanweb.entity.XpEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;

public interface XpEventRepository extends JpaRepository<XpEvent, Long> {

    boolean existsByUserIdAndRefKey(Long userId, String refKey);

    long countByUserIdAndSourceAndAwardedOn(Long userId, String source, LocalDate day);

    @Query("select coalesce(sum(e.amount), 0) from XpEvent e where e.userId = :userId")
    long totalXp(@Param("userId") Long userId);

    @Query("select coalesce(sum(e.amount), 0) from XpEvent e where e.userId = :userId and e.awardedOn = :day")
    long xpOn(@Param("userId") Long userId, @Param("day") LocalDate day);
}
