package com.typeforsheet.backend.domain.home.service;

import com.typeforsheet.backend.domain.home.dto.response.HomeRankingResponse;
import com.typeforsheet.backend.domain.home.repository.HomeRankingCountRow;
import com.typeforsheet.backend.domain.home.repository.HomeRankingRepository;
import com.typeforsheet.backend.domain.music.dto.ResolveMusicRequest;
import com.typeforsheet.backend.domain.music.entity.ExternalIdType;
import com.typeforsheet.backend.domain.music.entity.MusicExternalId;
import com.typeforsheet.backend.domain.music.entity.MusicProvider;
import com.typeforsheet.backend.domain.music.entity.MusicType;
import com.typeforsheet.backend.domain.music.repository.MusicExternalIdRepository;
import com.typeforsheet.backend.domain.music.service.AlbumDetailService;
import com.typeforsheet.backend.domain.music.service.MusicResolveService;
import com.typeforsheet.backend.domain.search.provider.MusicBrainzCatalogProvider;
import com.typeforsheet.backend.global.exception.BusinessException;
import com.typeforsheet.backend.global.exception.ErrorCode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class HomeRankingService {

  private static final Logger log = LoggerFactory.getLogger(HomeRankingService.class);

  private static final int MAX_RANKINGS = 10;
  private static final int MAX_CACHED_TRACKS = 1024;
  private static final Duration REPRESENTATIVE_ALBUM_TTL = Duration.ofMinutes(10);
  private static final Duration RANKING_STAGE_LOOKUP_BUDGET = Duration.ofSeconds(10);

  private final HomeRankingRepository rankings;
  private final MusicExternalIdRepository externalIds;
  private final MusicBrainzCatalogProvider catalog;
  private final MusicResolveService musicResolver;
  private final AlbumDetailService albums;
  private final Clock clock;
  private final Map<Long, CachedRepresentativeAlbum> representativeAlbums = new LinkedHashMap<>();

  public List<HomeRankingResponse> getRankings() {

    LocalDateTime now = LocalDateTime.now(clock).truncatedTo(ChronoUnit.MICROS);
    LocalDateTime from = now.minusHours(1);

    List<HomeRankingCountRow> rows = rankings.aggregatePublicRecords(from, now);

    if (rows.isEmpty()) {
      return List.of();
    }

    long representativeLookupDeadline = System.nanoTime() + RANKING_STAGE_LOOKUP_BUDGET.toNanos();
    Map<Long, AlbumTotals> totalsByAlbum = new HashMap<>();
    boolean trackLookupBudgetExhausted = false;

    // 동일 대표 releaseGroupId를 여러 곡이 공유해도 한 번만 연결한다.
    Map<String, Long> resolvedAlbumIds = new HashMap<>();

    for (HomeRankingCountRow row : rows) {
      if (row.getMusicType() == MusicType.TRACK && !hasLookupBudget(representativeLookupDeadline)) {
        if (!trackLookupBudgetExhausted) {
          log.warn("Home ranking representative album lookup budget exhausted");
          trackLookupBudgetExhausted = true;
        }
        continue;
      }

      try {
        Long albumId;

        if (row.getMusicType() == MusicType.ALBUM) {
          albumId = row.getMusicId();
        } else if (row.getMusicType() == MusicType.TRACK) {
          albumId = resolveAlbumForTrack(row.getMusicId(), resolvedAlbumIds);
        } else {
          throw new IllegalStateException("지원하지 않는 음악 유형입니다: " + row.getMusicType());
        }

        // 대표 앨범 후보가 없거나 조회에 실패한 곡은 해당 집계만 제외한다.
        if (albumId == null) {
          continue;
        }

        totalsByAlbum.computeIfAbsent(albumId, ignored -> new AlbumTotals()).add(row);
      } catch (BusinessException exception) {
        if (!isRecoverableMusicLookupFailure(exception)) {
          throw exception;
        }
        log.warn(
            "Skipping home ranking music {} after metadata lookup failed: {}",
            row.getMusicId(),
            exception.getErrorCode());
      }
    }

    List<AlbumRank> ordered =
        totalsByAlbum.entrySet().stream()
            .map(
                entry ->
                    new AlbumRank(
                        entry.getKey(), entry.getValue().score(), entry.getValue().latestCreatedAt))
            .sorted(
                Comparator.comparingLong(AlbumRank::score)
                    .reversed()
                    .thenComparing(AlbumRank::latestCreatedAt, Comparator.reverseOrder())
                    .thenComparing(AlbumRank::albumId))
            .toList();

    // 대표 앨범 조회 시간과 별도로 상세 조회 예산을 확보한다.
    long albumDetailLookupDeadline = System.nanoTime() + RANKING_STAGE_LOOKUP_BUDGET.toNanos();

    // 일부 앨범 메타데이터 조회에 실패해도 다음 순위의 앨범으로 응답을 채운다.
    List<HomeRankingResponse> responses = new ArrayList<>(MAX_RANKINGS);
    for (AlbumRank rank : ordered) {
      if (!hasLookupBudget(albumDetailLookupDeadline)) {
        log.warn("Home ranking album detail lookup budget exhausted");
        break;
      }

      try {
        var album = albums.getAlbum(rank.albumId());
        responses.add(
            new HomeRankingResponse(
                rank.albumId(),
                album.title(),
                album.artistName(),
                album.coverImageUrl(),
                rank.score()));
        if (responses.size() == MAX_RANKINGS) {
          break;
        }
      } catch (BusinessException exception) {
        if (!isRecoverableMusicLookupFailure(exception)) {
          throw exception;
        }
        log.warn(
            "Skipping home ranking album {} after metadata lookup failed: {}",
            rank.albumId(),
            exception.getErrorCode());
      }
    }
    return List.copyOf(responses);
  }

  private boolean hasLookupBudget(long deadlineNanos) {
    return System.nanoTime() < deadlineNanos;
  }

  private boolean isRecoverableMusicLookupFailure(BusinessException exception) {
    ErrorCode errorCode = exception.getErrorCode();
    return errorCode == ErrorCode.MUSIC_CATALOG_UNAVAILABLE
        || errorCode == ErrorCode.MUSIC_EXTERNAL_ID_NOT_FOUND
        || errorCode == ErrorCode.MUSIC_MAPPING_MISSING
        || errorCode == ErrorCode.ALBUM_NOT_FOUND;
  }

  private Long resolveAlbumForTrack(Long trackId, Map<String, Long> resolvedAlbumIds) {

    String recordingId =
        externalIds
            .findFirstByMusicItem_IdAndProviderAndExternalIdTypeOrderByIdAsc(
                trackId, MusicProvider.MUSICBRAINZ, ExternalIdType.RECORDING)
            .map(MusicExternalId::getExternalId)
            .orElseThrow(() -> new BusinessException(ErrorCode.MUSIC_MAPPING_MISSING));

    String releaseGroupId = findRepresentativeAlbum(trackId, recordingId);

    if (releaseGroupId == null) {
      return null;
    }

    // 기존 resolver는 매핑이 있으면 조회하고,
    // 없으면 canonical ID를 검증한 뒤 내부 앨범 ID를 등록한다.
    return resolvedAlbumIds.computeIfAbsent(
        releaseGroupId,
        id ->
            musicResolver
                .resolve(new ResolveMusicRequest("MUSICBRAINZ", "RELEASE_GROUP", id))
                .musicId());
  }

  private String findRepresentativeAlbum(Long trackId, String recordingId) {
    synchronized (representativeAlbums) {
      CachedRepresentativeAlbum cached = representativeAlbums.get(trackId);
      if (cached != null
          && cached.recordingId().equals(recordingId)
          && clock.instant().isBefore(cached.expiresAt())) {
        return cached.releaseGroupId();
      }
    }

    // 외부 호출 중에는 캐시 잠금을 유지하지 않는다.
    String releaseGroupId = catalog.findRepresentativeReleaseGroupId(recordingId);
    synchronized (representativeAlbums) {
      representativeAlbums.put(
          trackId,
          new CachedRepresentativeAlbum(
              recordingId, releaseGroupId, clock.instant().plus(REPRESENTATIVE_ALBUM_TTL)));
      if (representativeAlbums.size() > MAX_CACHED_TRACKS) {
        representativeAlbums.remove(representativeAlbums.keySet().iterator().next());
      }
    }
    return releaseGroupId;
  }

  private record CachedRepresentativeAlbum(
      String recordingId, String releaseGroupId, Instant expiresAt) {}

  private record AlbumRank(Long albumId, long score, LocalDateTime latestCreatedAt) {}

  private static final class AlbumTotals {

    private long recordCount;
    private long ratedRecordCount;
    private LocalDateTime latestCreatedAt;

    private void add(HomeRankingCountRow row) {

      recordCount = Math.addExact(recordCount, row.getRecordCount());

      ratedRecordCount = Math.addExact(ratedRecordCount, row.getRatedRecordCount());

      LocalDateTime candidate = row.getLatestCreatedAt();

      if (latestCreatedAt == null || candidate.isAfter(latestCreatedAt)) {
        latestCreatedAt = candidate;
      }
    }

    private long score() {
      return Math.addExact(recordCount, ratedRecordCount);
    }
  }
}
