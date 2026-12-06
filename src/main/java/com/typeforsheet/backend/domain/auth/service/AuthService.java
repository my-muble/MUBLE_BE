package com.typeforsheet.backend.domain.auth.service;

import com.typeforsheet.backend.domain.user.entity.SocialAccount;
import com.typeforsheet.backend.domain.user.entity.SocialProvider;
import com.typeforsheet.backend.domain.user.entity.User;
import com.typeforsheet.backend.domain.user.repository.SocialAccountRepository;
import com.typeforsheet.backend.domain.user.repository.UserRepository;
import com.typeforsheet.backend.domain.user.service.MuseIdIssuer;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AuthService {

  private final UserRepository userRepository;
  private final SocialAccountRepository socialAccountRepository;
  private final MuseIdIssuer museIdIssuer;
  private final EntityManager entityManager;

  @Transactional
  public User findOrCreateUser(SocialProvider provider, String providerUserId) {

    return socialAccountRepository
        .findByProviderAndProviderUserId(provider, providerUserId)
        .map(SocialAccount::getUser)
        .map(this::ensureMuseId)
        .orElseGet(() -> createUser(provider, providerUserId));
  }

  private User ensureMuseId(User user) {
    if (user.getMuseId() == null) {
      entityManager.refresh(user, LockModeType.PESSIMISTIC_WRITE);
      if (user.getMuseId() == null) {
        user.assignMuseId(museIdIssuer.issue());
      }
    }
    return user;
  }

  private User createUser(SocialProvider provider, String providerUserId) {

    User user = new User(null);
    user.assignMuseId(museIdIssuer.issue());
    userRepository.save(user);

    SocialAccount socialAccount = new SocialAccount(user, provider, providerUserId);

    socialAccountRepository.save(socialAccount);

    return user;
  }
}
