package com.typeforsheet.backend.domain.user.service;

import com.typeforsheet.backend.global.exception.BusinessException;
import com.typeforsheet.backend.global.exception.ErrorCode;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class MuseIdIssuer {

  private static final int MAX_SERIAL = 99_999;

  private final JdbcTemplate jdbc;

  @Transactional(propagation = Propagation.MANDATORY)
  public String issue() {
    Integer drawOrder =
        jdbc.queryForObject(
            "SELECT next_serial FROM muse_id_sequence WHERE id = 1 FOR UPDATE", Integer.class);
    if (drawOrder == null) {
      throw new IllegalStateException("MUSE ID 일련번호를 조회하지 못했습니다.");
    }
    if (drawOrder > MAX_SERIAL) {
      throw new BusinessException(ErrorCode.MUSE_ID_EXHAUSTED);
    }

    Integer serial =
        jdbc.queryForObject(
            "SELECT serial_number FROM muse_id_pool WHERE draw_order = ?",
            Integer.class,
            drawOrder);
    if (serial == null) {
      throw new IllegalStateException("발급할 MUSE ID 번호를 조회하지 못했습니다.");
    }

    jdbc.update("UPDATE muse_id_sequence SET next_serial = ? WHERE id = 1", drawOrder + 1);
    return String.format(Locale.ROOT, "MUSE-%05d", serial);
  }
}
