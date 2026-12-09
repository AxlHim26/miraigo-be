package com.example.japanweb.repository;

import com.example.japanweb.entity.XpEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;

public interface XpEventRepository extends JpaRepository<XpEvent, Long> {

    boolean existsByUserIdAndRefKey(Long userId, String refKey);

    long countByUserIdAndSourceAndAwardedOn(Long userId, String source, LocalDate day);

    @Query("select coalesce(sum(e.amount), 0) from XpEvent e where e.userId = :userId")
    long totalXp(@Param("userId") Long userId);

    interface WeeklyTotal {
        String getUsername();

        long getXp();
    }

    /** The best learners of a period; ties are broken by name so the order is stable. */
    @Query(value = """
            select u.username as username, sum(e.amount) as xp
            from xp_events e join users u on u.id = e.user_id
            where e.awarded_on between :from and :to
            group by u.id, u.username
            having sum(e.amount) > 0
            order by xp desc, u.username asc
            limit :limit""", nativeQuery = true)
    List<WeeklyTotal> topBetween(@Param("from") LocalDate from, @Param("to") LocalDate to, @Param("limit") int limit);

    @Query("select coalesce(sum(e.amount), 0) from XpEvent e where e.userId = :userId and e.awardedOn between :from and :to")
    long xpBetween(@Param("userId") Long userId, @Param("from") LocalDate from, @Param("to") LocalDate to);

    /** How many learners earned more than the given amount in the period. */
    @Query(value = """
            select count(*) from (
              select user_id from xp_events where awarded_on between :from and :to
              group by user_id having sum(amount) > :xp) t""", nativeQuery = true)
    long countAbove(@Param("from") LocalDate from, @Param("to") LocalDate to, @Param("xp") long xp);

    @Query("select coalesce(sum(e.amount), 0) from XpEvent e where e.userId = :userId and e.awardedOn = :day")
    long xpOn(@Param("userId") Long userId, @Param("day") LocalDate day);
}
