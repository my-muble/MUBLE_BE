package com.typeforsheet.backend.domain.user.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.typeforsheet.backend.domain.auth.service.AuthService;
import com.typeforsheet.backend.domain.user.entity.SocialProvider;
import java.util.HashSet;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

@SpringBootTest
class MuseIdIntegrationTest {

  @Autowired AuthService authService;
  @Autowired UserService userService;

  @Test
  void allocatesUniqueIdsForConcurrentSignupsAndPreservesThemOnProfileUpdates() throws Exception {
    String signupPrefix = UUID.randomUUID().toString();
    var signups =
        IntStream.range(0, 6)
            .<Callable<String>>mapToObj(
                i ->
                    () ->
                        authService
                            .findOrCreateUser(SocialProvider.KAKAO, signupPrefix + i)
                            .getMuseId())
            .toList();

    try (var executor = Executors.newFixedThreadPool(signups.size())) {
      var ids = new HashSet<String>();
      for (var signup : executor.invokeAll(signups)) {
        String museId = signup.get();
        assertThat(museId).matches("MUSE-[0-9]{5}");
        assertThat(ids.add(museId)).isTrue();
      }

      var existing = authService.findOrCreateUser(SocialProvider.KAKAO, signupPrefix + "0");
      assertThat(existing.getMuseId()).isIn(ids);
      assertThat(userService.updateNickname(existing.getId(), "새 닉네임").museId())
          .isEqualTo(existing.getMuseId());
      assertThat(userService.getMyProfile(existing.getId()).museId())
          .isEqualTo(existing.getMuseId());
    }
  }

  @Test
  void migrationBackfillsExistingUsersAndSeedsTheNextSerial() {
    var dataSource =
        new DriverManagerDataSource(
            "jdbc:h2:mem:muse_migration;MODE=MySQL;DB_CLOSE_DELAY=-1", "sa", "");
    Flyway.configure().dataSource(dataSource).target("8").load().migrate();
    var jdbc = new JdbcTemplate(dataSource);
    jdbc.update("INSERT INTO users (id, nickname) VALUES (9, 'earlier'), (81, 'later')");

    Flyway.configure().dataSource(dataSource).load().migrate();

    assertThat(jdbc.queryForList("SELECT muse_id FROM users ORDER BY id", String.class))
        .containsExactly("MUSE-00001", "MUSE-00002");
    assertThat(jdbc.queryForObject("SELECT next_serial FROM muse_id_sequence", Integer.class))
        .isEqualTo(3);
    assertThatThrownBy(() -> jdbc.update("UPDATE users SET muse_id = 'MUSE-00001' WHERE id = 81"))
        .isInstanceOf(DataIntegrityViolationException.class);
  }
}
