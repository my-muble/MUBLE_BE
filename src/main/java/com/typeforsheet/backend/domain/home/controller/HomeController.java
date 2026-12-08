package com.typeforsheet.backend.domain.home.controller;

import com.typeforsheet.backend.domain.home.dto.response.HomePublicRecordResponse;
import com.typeforsheet.backend.domain.home.dto.response.HomeRankingResponse;
import com.typeforsheet.backend.domain.home.service.HomePublicRecordService;
import com.typeforsheet.backend.domain.home.service.HomeRankingService;
import com.typeforsheet.backend.global.response.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "홈", description = "홈 화면 공개 기록 조회 API")
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/home")
@SecurityRequirement(name = "bearerAuth")
public class HomeController {

  private final HomePublicRecordService publicRecordService;
  private final HomeRankingService rankingService;

  @Operation(
      summary = "타인 공개 기록 조회",
      description =
          "로그인한 사용자를 제외한 타인의 공개 기록을 최초 작성일 최신순으로 최대 10개 조회합니다. 앨범과 곡을 모두 포함하며, 본문과 별점은 미입력 시 null입니다.")
  @ApiResponses(
      value = {
        @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "200",
            description = "타인 공개 기록 조회 성공",
            useReturnTypeSchema = true,
            content =
                @Content(
                    mediaType = "application/json",
                    examples = {
                      @ExampleObject(
                          name = "공개 기록 조회",
                          summary = "타인의 공개 기록이 있는 경우",
                          value =
                              """
                                  {
                                    "success": true,
                                    "code": "SUCCESS",
                                    "message": "타인 공개 기록 조회에 성공했습니다.",
                                    "data": [
                                      {
                                        "recordId": 303,
                                        "authorNickname": "민지",
                                        "music": {
                                          "musicId": 123,
                                          "type": "ALBUM",
                                          "title": "Palette",
                                          "artistName": "IU",
                                          "coverImageUrl": "https://example.com/album-cover.jpg"
                                        },
                                        "rating": 4.5,
                                        "contentPreview": null,
                                        "createdAt": "2026-11-25T10:40:00"
                                      }
                                    ]
                                  }
                                  """),
                      @ExampleObject(
                          name = "공개 기록 없음",
                          summary = "조회할 공개 기록이 없는 경우",
                          value =
                              """
                                  {
                                    "success": true,
                                    "code": "SUCCESS",
                                    "message": "타인 공개 기록 조회에 성공했습니다.",
                                    "data": []
                                  }
                                  """)
                    })),
        @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "401",
            description = "인증 실패",
            content =
                @Content(
                    mediaType = "application/json",
                    examples =
                        @ExampleObject(
                            name = "유효하지 않은 Access Token",
                            value =
                                """
                        {
                          "success": false,
                          "code": "INVALID_ACCESS_TOKEN",
                          "message": "유효하지 않거나 만료된 Access Token입니다.",
                          "data": null
                        }
                        """)))
      })
  @GetMapping("/public-records")
  public ApiResponse<List<HomePublicRecordResponse>> getPublicRecords(
      @AuthenticationPrincipal Jwt jwt) {

    Long userId = Long.valueOf(jwt.getSubject());

    List<HomePublicRecordResponse> records = publicRecordService.getPublicRecords(userId);

    return ApiResponse.success("타인 공개 기록 조회에 성공했습니다.", records);
  }

  @Operation(
      summary = "홈 앨범 랭킹 조회",
      description =
          "최근 1시간 내 작성된 공개 기록을 기반으로 앨범별 점수를 집계해 상위 10개 앨범을 조회합니다. 일부 음악 정보 조회에 실패하면 해당 항목을 제외하고 조회 가능한 결과를 반환합니다.")
  @ApiResponses(
      value = {
        @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "200",
            description = "앨범 랭킹 조회 성공",
            useReturnTypeSchema = true,
            content =
                @Content(
                    mediaType = "application/json",
                    examples = {
                      @ExampleObject(
                          name = "앨범 랭킹",
                          summary = "집계 대상 공개 기록이 있는 경우",
                          value =
                              """
                                {
                                  "success": true,
                                  "code": "SUCCESS",
                                  "message": "홈 앨범 랭킹 조회에 성공했습니다.",
                                  "data": [
                                    {
                                      "albumId": 123,
                                      "title": "Palette",
                                      "artistName": "IU",
                                      "coverImageUrl": "https://example.com/album-cover.jpg",
                                      "rankingScore": 5
                                    },
                                    {
                                      "albumId": 456,
                                      "title": "Example Album",
                                      "artistName": "Example Artist",
                                      "coverImageUrl": null,
                                      "rankingScore": 3
                                    }
                                  ]
                                }
                                """),
                      @ExampleObject(
                          name = "빈 랭킹",
                          summary = "집계할 앨범이 없는 경우",
                          value =
                              """
                                {
                                  "success": true,
                                  "code": "SUCCESS",
                                  "message": "홈 앨범 랭킹 조회에 성공했습니다.",
                                  "data": []
                                }
                                """)
                    })),
        @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "401",
            description = "인증 정보가 없거나 Access Token이 유효하지 않음",
            content =
                @Content(
                    mediaType = "application/json",
                    schema = @Schema(implementation = ApiResponse.class))),
        @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "404",
            description = "대표 음악 또는 외부 앨범을 찾을 수 없음 (MUSIC_EXTERNAL_ID_NOT_FOUND)",
            content =
                @Content(
                    mediaType = "application/json",
                    schema = @Schema(implementation = ApiResponse.class))),
        @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "409",
            description = "동일한 음악의 내부 ID 매핑 충돌 (MUSIC_MAPPING_CONFLICT)",
            content =
                @Content(
                    mediaType = "application/json",
                    schema = @Schema(implementation = ApiResponse.class))),
        @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "500",
            description = "음악 외부 ID 매핑 누락 (MUSIC_MAPPING_MISSING) 또는 내부 오류",
            content =
                @Content(
                    mediaType = "application/json",
                    schema = @Schema(implementation = ApiResponse.class))),
        @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "502",
            description = "MusicBrainz 조회 실패 (MUSIC_CATALOG_UNAVAILABLE)",
            content =
                @Content(
                    mediaType = "application/json",
                    schema = @Schema(implementation = ApiResponse.class)))
      })
  @GetMapping("/rankings")
  public ApiResponse<List<HomeRankingResponse>> getRankings() {

    List<HomeRankingResponse> results = rankingService.getRankings();

    return ApiResponse.success("홈 앨범 랭킹 조회에 성공했습니다.", results);
  }
}
