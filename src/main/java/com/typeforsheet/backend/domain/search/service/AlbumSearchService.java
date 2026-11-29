package com.typeforsheet.backend.domain.search.service;

import com.typeforsheet.backend.domain.music.entity.ExternalIdType;
import com.typeforsheet.backend.domain.music.entity.MusicProvider;
import com.typeforsheet.backend.domain.record.repository.MusicRecordRepository;
import com.typeforsheet.backend.domain.search.dto.response.MusicSearchResponses.Album;
import com.typeforsheet.backend.domain.search.dto.response.MusicSearchResponses.AlbumWithMyRating;
import com.typeforsheet.backend.domain.search.dto.response.MusicSearchResponses.SearchPage;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class AlbumSearchService {

  private final MusicSearchService musicSearchService;
  private final MusicRecordRepository musicRecordRepository;

  public SearchPage<AlbumWithMyRating> searchAlbums(
      String query, int limit, int offset, Long userId) {
    SearchPage<Album> page = musicSearchService.searchAlbums(query, limit, offset);

    if (page.results().isEmpty()) {
      return new SearchPage<>(List.of(), page.total(), page.limit(), page.offset());
    }

    List<String> externalIds =
        page.results().stream().map(album -> album.reference().id()).distinct().toList();

    Map<String, Double> ratingsByExternalId = new HashMap<>();
    for (var rating :
        musicRecordRepository.findLatestAlbumRatings(
            userId, MusicProvider.MUSICBRAINZ, ExternalIdType.RELEASE_GROUP, externalIds)) {
      ratingsByExternalId.put(rating.getExternalId(), rating.getRatingHalfSteps() / 2.0);
    }

    List<AlbumWithMyRating> results =
        page.results().stream()
            .map(
                album ->
                    AlbumWithMyRating.from(album, ratingsByExternalId.get(album.reference().id())))
            .toList();

    return new SearchPage<>(results, page.total(), page.limit(), page.offset());
  }
}
