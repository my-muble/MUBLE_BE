package com.typeforsheet.backend.domain.user.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import java.util.Objects;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "users")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class User {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(name = "muse_id", length = 10, unique = true)
  private String museId;

  @Column(length = 50)
  private String nickname;

  @Column(name = "created_at", nullable = false, insertable = false, updatable = false)
  private LocalDateTime createdAt;

  @Column(name = "updated_at", nullable = false, insertable = false, updatable = false)
  private LocalDateTime updatedAt;

  public User(String nickname) {
    this.nickname = nickname;
  }

  public void assignMuseId(String museId) {
    if (this.museId != null) {
      throw new IllegalStateException("MUSE ID가 이미 발급되었습니다.");
    }
    this.museId = Objects.requireNonNull(museId);
  }

  public void updateNickname(String nickname) {
    this.nickname = nickname;
  }
}
