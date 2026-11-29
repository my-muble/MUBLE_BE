package com.typeforsheet.backend.domain.record.repository;

import com.typeforsheet.backend.domain.music.entity.ExternalIdType;
import com.typeforsheet.backend.domain.music.entity.MusicProvider;
import com.typeforsheet.backend.domain.record.entity.MusicRecord;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MusicRecordRepository extends JpaRepository<MusicRecord, Long> {
  @EntityGraph(attributePaths = {"user", "musicItem"})
  Optional<MusicRecord> findWithUserAndMusicItemById(Long id);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("SELECT r FROM MusicRecord r WHERE r.id = :id")
  Optional<MusicRecord> findByIdForUpdate(@Param("id") Long id);

  interface LatestAlbumRating {
    String getExternalId();

    Byte getRatingHalfSteps();
  }

  @Query(
      """
      SELECT ext.externalId AS externalId, r.ratingHalfSteps AS ratingHalfSteps
      FROM MusicExternalId ext, MusicRecord r
      WHERE ext.musicItem.id = r.musicItem.id
        AND ext.provider = :provider
        AND ext.externalIdType = :idType
        AND ext.externalId IN :externalIds
        AND r.user.id = :userId
        AND r.ratingHalfSteps IS NOT NULL
        AND NOT EXISTS (
          SELECT newer.id
          FROM MusicRecord newer
          WHERE newer.user.id = r.user.id
            AND newer.musicItem.id = r.musicItem.id
            AND newer.ratingHalfSteps IS NOT NULL
            AND (
              newer.createdAt > r.createdAt
              OR (newer.createdAt = r.createdAt AND newer.id > r.id)
            )
        )
      """)
  List<LatestAlbumRating> findLatestAlbumRatings(
      @Param("userId") Long userId,
      @Param("provider") MusicProvider provider,
      @Param("idType") ExternalIdType idType,
      @Param("externalIds") List<String> externalIds);
}
