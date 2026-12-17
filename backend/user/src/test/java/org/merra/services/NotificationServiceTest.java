package org.merra.services;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.merra.dto.NotificationFeedResponse;
import org.merra.dto.NotificationResponse;
import org.merra.entities.Notification;
import org.merra.entities.UserAccount;
import org.merra.enums.NotificationScope;
import org.merra.enums.NotificationType;
import org.merra.multitenancy.ActiveOrganizationContextResolver;
import org.merra.repositories.NotificationRepository;
import org.merra.repositories.UserAccountRepository;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;

class NotificationServiceTest {

    private NotificationRepository notificationRepository;
    private UserAccountRepository userAccountRepository;
    private ActiveOrganizationContextResolver orgContextResolver;
    private NotificationService notificationService;

    private UserAccount alice;
    private UserAccount bob;
    private UUID orgId;

    @BeforeEach
    void setUp() {
        notificationRepository = mock(NotificationRepository.class);
        userAccountRepository = mock(UserAccountRepository.class);
        orgContextResolver = mock(ActiveOrganizationContextResolver.class);
        notificationService = new NotificationService(notificationRepository, userAccountRepository, orgContextResolver);

        alice = new UserAccount("alice@merra.example", "secret");
        ReflectionTestUtils.setField(alice, "userId", UUID.randomUUID());
        alice.setFirstName("Alice");
        alice.setLastName("Smith");
        alice.setIsEnabled(true);

        bob = new UserAccount("bob@merra.example", "secret");
        ReflectionTestUtils.setField(bob, "userId", UUID.randomUUID());
        bob.setIsEnabled(true);

        orgId = UUID.randomUUID();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void accountSetupNotificationIsCreatedOnlyOnce() {
        String expectedKey = "ACCOUNT_SETUP:" + alice.getUserId();
        when(notificationRepository.existsByDeduplicationKey(expectedKey))
                .thenReturn(false)
                .thenReturn(true);
        when(notificationRepository.save(any(Notification.class))).thenAnswer(inv -> {
            Notification n = inv.getArgument(0);
            n.setId(UUID.randomUUID());
            n.setCreatedAt(OffsetDateTime.now());
            return n;
        });

        Optional<NotificationResponse> first = notificationService.notifyUserAccountSetupCompletedOnce(alice);
        Optional<NotificationResponse> second = notificationService.notifyUserAccountSetupCompletedOnce(alice);

        assertTrue(first.isPresent());
        assertEquals(NotificationScope.USER, first.get().scope());
        assertEquals(NotificationType.ACCOUNT_SETUP_COMPLETED, first.get().type());
        assertTrue(second.isEmpty());
        verify(notificationRepository, times(1)).save(any(Notification.class));
    }

    @Test
    void organizationCreatedNotificationIsCreatedOnlyOnce() {
        String expectedKey = "ORG_CREATED:" + orgId;
        when(notificationRepository.existsByDeduplicationKey(expectedKey))
                .thenReturn(false)
                .thenReturn(true);
        when(notificationRepository.save(any(Notification.class))).thenAnswer(inv -> {
            Notification n = inv.getArgument(0);
            n.setId(UUID.randomUUID());
            n.setCreatedAt(OffsetDateTime.now());
            return n;
        });

        Optional<NotificationResponse> first = notificationService.notifyOrganizationCreatedOnce(orgId, "Acme Corp");
        Optional<NotificationResponse> second = notificationService.notifyOrganizationCreatedOnce(orgId, "Acme Corp");

        assertTrue(first.isPresent());
        assertEquals(NotificationScope.ORGANIZATION, first.get().scope());
        assertEquals(NotificationType.ORGANIZATION_CREATED, first.get().type());
        assertEquals(orgId, first.get().organizationId());
        assertTrue(second.isEmpty());
        verify(notificationRepository, times(1)).save(any(Notification.class));
    }

    @Test
    void invitationNotificationInstructsUserToCheckEmail() {
        UUID invitationId = UUID.randomUUID();
        when(notificationRepository.existsByDeduplicationKey("ORG_INVITATION:" + invitationId)).thenReturn(false);
        when(notificationRepository.save(any(Notification.class))).thenAnswer(inv -> {
            Notification n = inv.getArgument(0);
            n.setId(UUID.randomUUID());
            n.setCreatedAt(OffsetDateTime.now());
            return n;
        });

        Optional<NotificationResponse> res = notificationService.notifyUserInvitation(
                alice, orgId, "Acme Corp", "STANDARD", invitationId);

        assertTrue(res.isPresent());
        assertEquals(NotificationType.ORGANIZATION_INVITATION, res.get().type());
        assertTrue(res.get().message().toLowerCase().contains("check your email"));
    }

    @Test
    void idleUserWithoutOrganizationReceivesOnlyUserNotifications() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(alice, null, alice.getAuthorities()));
        when(orgContextResolver.resolveActiveOrganizationId(alice.getUserId(), null)).thenReturn(Optional.empty());

        Notification userNotif = new Notification();
        userNotif.setId(UUID.randomUUID());
        userNotif.setScope(NotificationScope.USER);
        userNotif.setRecipientUser(alice);
        userNotif.setType(NotificationType.ACCOUNT_SETUP_COMPLETED);
        userNotif.setTitle("Welcome");
        userNotif.setMessage("Setup done");
        userNotif.setCreatedAt(OffsetDateTime.now());

        when(notificationRepository.findUserNotifications(
                eq(NotificationScope.USER), eq(alice.getUserId()), eq(false), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(userNotif)));
        when(notificationRepository.countUnreadUserNotifications(alice.getUserId())).thenReturn(1L);

        NotificationFeedResponse feed = notificationService.getNotifications("ALL", false, 0, 20, null);

        assertEquals(1, feed.notifications().size());
        assertEquals(1L, feed.unreadCount());
        verify(notificationRepository, never()).findCombinedNotifications(any(), any(), anyBoolean(), any());
    }

    @Test
    void markAsReadRejectsUnauthorizedUserOrNonMember() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(bob, null, bob.getAuthorities()));

        Notification aliceNotif = new Notification();
        UUID notifId = UUID.randomUUID();
        aliceNotif.setId(notifId);
        aliceNotif.setScope(NotificationScope.USER);
        aliceNotif.setRecipientUser(alice);
        aliceNotif.setType(NotificationType.ORGANIZATION_INVITATION);
        aliceNotif.setTitle("Invite");
        aliceNotif.setMessage("Check email");

        when(notificationRepository.findById(notifId)).thenReturn(Optional.of(aliceNotif));
        assertThrows(AccessDeniedException.class, () -> notificationService.markAsRead(notifId));

        Notification orgNotif = new Notification();
        UUID orgNotifId = UUID.randomUUID();
        orgNotif.setId(orgNotifId);
        orgNotif.setScope(NotificationScope.ORGANIZATION);
        orgNotif.setOrganizationId(orgId);
        orgNotif.setType(NotificationType.ORGANIZATION_CREATED);
        orgNotif.setTitle("Org Created");
        orgNotif.setMessage("Welcome");

        when(notificationRepository.findById(orgNotifId)).thenReturn(Optional.of(orgNotif));
        when(orgContextResolver.isActiveMember(bob.getUserId(), orgId)).thenReturn(false);
        assertThrows(AccessDeniedException.class, () -> notificationService.dismissNotification(orgNotifId));
    }
}
