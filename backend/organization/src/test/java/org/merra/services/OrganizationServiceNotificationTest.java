package org.merra.services;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.merra.dto.CreateOrganizationRequest;
import org.merra.dto.NewOrganizationResponse;
import org.merra.entities.Organization;
import org.merra.entities.OrganizationMembers;
import org.merra.entities.OrganizationType;
import org.merra.entities.UserAccount;
import org.merra.entities.UserWorkspaceState;
import org.merra.mapper.OrganizationAffiliationMapper;
import org.merra.mapper.OrganizationMapper;
import org.merra.multitenancy.TenantProvisioner;
import org.merra.repositories.AddressTypeRepository;
import org.merra.repositories.CountryRepository;
import org.merra.repositories.InvoiceRepository;
import org.merra.repositories.OrganizationMembersRepository;
import org.merra.repositories.OrganizationRepository;
import org.merra.repositories.OrganizationTypeRepository;
import org.merra.repositories.UserAccountRepository;
import org.merra.repositories.UserWorkspaceStateRepository;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;

class OrganizationServiceNotificationTest {

    private OrganizationRepository organizationRepository;
    private OrganizationTypeRepository organizationTypeRepository;
    private OrganizationMembersRepository organizationMembersRepository;
    private UserWorkspaceStateRepository userWorkspaceStateRepository;
    private UserAccountRepository userAccountRepository;
    private NotificationService notificationService;
    private NotificationEmailService notificationEmailService;
    private OrganizationService organizationService;

    private Organization organization;
    private UserAccount adminUser;
    private UserAccount memberUser;

    @SuppressWarnings("unchecked")
    @BeforeEach
    void setUp() {
        organizationRepository = mock(OrganizationRepository.class);
        organizationTypeRepository = mock(OrganizationTypeRepository.class);
        organizationMembersRepository = mock(OrganizationMembersRepository.class);
        userWorkspaceStateRepository = mock(UserWorkspaceStateRepository.class);
        userAccountRepository = mock(UserAccountRepository.class);
        notificationService = mock(NotificationService.class);
        notificationEmailService = mock(NotificationEmailService.class);

        RedisTemplate<String, Object> redisTemplate = mock(RedisTemplate.class);
        ValueOperations<String, Object> valueOps = mock(ValueOperations.class);
        when(redisTemplate.opsForValue()).thenReturn(valueOps);

        OrganizationMapper orgMapper = mock(OrganizationMapper.class);
        when(orgMapper.newOrganizationResponse(any(), any(), anyBoolean(), any()))
                .thenAnswer(inv -> new NewOrganizationResponse(inv.getArgument(0), null));

        organizationService = new OrganizationService(
                organizationRepository,
                mock(UserAccountService.class),
                organizationTypeRepository,
                mock(AddressTypeRepository.class),
                organizationMembersRepository,
                userWorkspaceStateRepository,
                mock(InvoiceRepository.class),
                mock(AccountService.class),
                mock(CountryRepository.class),
                userAccountRepository,
                orgMapper,
                mock(OrganizationAffiliationMapper.class),
                redisTemplate,
                mock(TenantProvisioner.class),
                notificationService,
                notificationEmailService);

        organization = new Organization();
        organization.setId(UUID.randomUUID());
        organization.setDisplayName("Merra Labs");
        organization.setLegalName("Merra Labs Inc");

        adminUser = new UserAccount("admin@merra.example", "secret");
        ReflectionTestUtils.setField(adminUser, "userId", UUID.randomUUID());

        memberUser = new UserAccount("member@merra.example", "secret");
        ReflectionTestUtils.setField(memberUser, "userId", UUID.randomUUID());
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void newOrganizationEmitsOneTimeOrganizationCreatedNotification() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(adminUser, null, adminUser.getAuthorities()));

        UUID typeId = UUID.randomUUID();
        OrganizationType type = new OrganizationType("COMPANY");
        ReflectionTestUtils.setField(type, "id", typeId);

        when(organizationRepository.existsByDisplayNameIgnoreCase("Merra Labs")).thenReturn(false);
        when(organizationTypeRepository.findById(typeId)).thenReturn(Optional.of(type));
        when(organizationRepository.save(any(Organization.class))).thenAnswer(inv -> {
            Organization o = inv.getArgument(0);
            if (o.getId() == null) {
                o.setId(organization.getId());
            }
            return o;
        });
        when(userWorkspaceStateRepository.findByUser(adminUser)).thenReturn(Optional.empty());

        CreateOrganizationRequest req = new CreateOrganizationRequest(
                "Merra Labs",
                "Merra Labs Inc",
                typeId,
                "contact@merra.example",
                "US",
                new CreateOrganizationRequest.FinancialYear(31, 12),
                "USD",
                List.of());

        organizationService.newOrganization(req);

        verify(notificationService, times(1))
                .notifyOrganizationCreatedOnce(organization.getId(), "Merra Labs");
    }

    @Test
    void updateMemberRoleAndRemoveMemberTriggerInAppNotificationAndEmail() {
        when(userWorkspaceStateRepository.findCurrentOrganizationByPrincipal()).thenReturn(Optional.of(organization));

        UUID memberRecordId = UUID.randomUUID();
        OrganizationMembers member = new OrganizationMembers();
        member.setId(memberRecordId);
        member.setOrganization(organization);
        member.setUser(memberUser);
        member.setEmail(memberUser.getEmail());
        member.setRole("VIEWER");
        member.setIsCreator(false);
        member.setIsInvited(true);
        member.setStatus("ACTIVE");

        when(organizationMembersRepository.findByIdAndOrganizationId(memberRecordId, organization.getId()))
                .thenReturn(Optional.of(member));
        when(organizationMembersRepository.save(any(OrganizationMembers.class))).thenAnswer(inv -> inv.getArgument(0));
        when(organizationMembersRepository.findMembersByOrganizationId(organization.getId())).thenReturn(List.of(member));

        organizationService.updateMemberRole(memberRecordId, "STANDARD");

        verify(notificationService, times(1)).notifyUserRoleChanged(
                eq(memberUser), eq(organization.getId()), eq("Merra Labs"), eq("Viewer"), eq("Standard"));
        verify(notificationEmailService, times(1)).sendMemberRoleChangedEmail(
                eq("member@merra.example"), eq("Merra Labs"), eq("Viewer"), eq("Standard"));

        when(organizationMembersRepository.countActiveMembershipsByUserId(memberUser.getUserId())).thenReturn(0L);
        when(userWorkspaceStateRepository.findByUserId(memberUser.getUserId()))
                .thenReturn(Optional.of(new UserWorkspaceState(memberUser, organization)));

        organizationService.removeMember(memberRecordId);

        verify(notificationService, times(1)).notifyUserRemovedFromOrganization(
                eq(memberUser), eq(organization.getId()), eq("Merra Labs"));
        verify(notificationEmailService, times(1)).sendMemberRemovedEmail(
                eq("member@merra.example"), eq("Merra Labs"));
    }
}
