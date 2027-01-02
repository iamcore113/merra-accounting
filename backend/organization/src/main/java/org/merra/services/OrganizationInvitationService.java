package org.merra.services;

import java.security.SecureRandom;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.Date;
import java.util.Hashtable;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

import javax.crypto.SecretKey;
import javax.naming.NamingException;
import javax.naming.directory.Attribute;
import javax.naming.directory.Attributes;
import javax.naming.directory.DirContext;
import javax.naming.directory.InitialDirContext;

import org.merra.dto.AcceptInvitationResponse;
import org.merra.dto.CreateInvitationRequest;
import org.merra.dto.InvitationResponse;
import org.merra.dto.RegisterAndAcceptInvitationRequest;
import org.merra.dto.VerifyInvitationResponse;
import org.merra.entities.Organization;
import org.merra.entities.OrganizationMembers;
import org.merra.entities.OrganizationNetworkKey;
import org.merra.entities.UserAccount;
import org.merra.entities.UserWorkspaceState;
import org.merra.enums.OrganizationRole;
import org.merra.enums.UserAccountStatusEn;
import org.merra.exceptions.OrganizationExceptions;
import org.merra.repositories.OrganizationMembersRepository;
import org.merra.repositories.OrganizationNetworkKeyRepository;
import org.merra.repositories.UserAccountRepository;
import org.merra.repositories.UserWorkspaceStateRepository;
import org.merra.security.OrganizationPrivilege;
import org.merra.utilities.RedisKeys;
import org.merra.utilities.SecurityUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.util.HtmlUtils;
import org.springframework.web.util.UriComponentsBuilder;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import jakarta.persistence.EntityNotFoundException;

@Service
public class OrganizationInvitationService {

    private static final Logger logger = LoggerFactory.getLogger(OrganizationInvitationService.class);
    public static final long INVITATION_DURATION_MS = 24L * 60 * 60 * 1000L;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final String INVITATION_TOKEN_TYPE = "ORGANIZATION_INVITATION";
    private static final Set<String> ALLOWED_ROLES = Set.of(
            OrganizationRole.ADMINISTRATOR.name(),
            OrganizationRole.STANDARD.name(),
            OrganizationRole.SALES.name(),
            OrganizationRole.PURCHASES.name(),
            OrganizationRole.SALES_AND_PURCHASES.name(),
            OrganizationRole.DRAFT_SALES_AND_PURCHASES.name(),
            OrganizationRole.VIEWER.name()
    );
    private static final Pattern STRICT_EMAIL_PATTERN = Pattern.compile(
            "^[A-Za-z0-9._%+-]+@[A-Za-z0-9-]+(\\.[A-Za-z0-9-]+)*\\.[A-Za-z]{2,24}$"
    );
    private static final List<String> KNOWN_EMAIL_DOMAINS = List.of(
            "gmail.com", "googlemail.com", "yahoo.com", "yahoo.co.uk", "ymail.com",
            "outlook.com", "hotmail.com", "live.com", "msn.com", "icloud.com",
            "aol.com", "protonmail.com", "proton.me", "zoho.com", "gmx.com", "mail.com"
    );
    private static final Set<String> TEST_SAFE_DOMAINS = Set.of(
            "example.com", "example.org", "example.net", "acme.com", "merra.example", "localhost"
    );

    @Value("${token.secret}")
    private String jwtSecret;

    @Value("${token.access-token-duration:3600000}")
    private long accessTokenDuration = 3600000L;

    @Value("${token.refresh-token-duration:604800000}")
    private long refreshTokenDuration = 604800000L;

    @Value("${app.frontend.url:http://localhost:4200}")
    private String frontendUrl;

    @Value("${spring.mail.username:noreply@merra.example}")
    private String emailFrom;

    private final OrganizationNetworkKeyRepository networkKeyRepository;
    private final UserWorkspaceStateRepository userWorkspaceStateRepository;
    private final OrganizationMembersRepository organizationMembersRepository;
    private final UserAccountRepository userAccountRepository;
    private final RedisTemplate<String, Object> redisTemplate;
    private final JavaMailSender mailSender;
    private final PasswordEncoder passwordEncoder;
    private final UserAccountService userAccountService;
    private final NotificationService notificationService;
    private final OrganizationProfileImageService organizationProfileImageService;

    /**
     * Convenience constructor for creating {@code OrganizationInvitationService} without optional
     * password-encoding or user-account-service dependencies.
     *
     * @param networkKeyRepository          repository for organization invitation keys
     * @param userWorkspaceStateRepository  repository for resolving the user's current workspace/organization
     * @param organizationMembersRepository repository for organization membership records
     * @param userAccountRepository         repository for user accounts
     * @param redisTemplate                 Redis template used to evict cached principal data
     * @param mailSender                    mail sender used to dispatch invitation emails
     */
    public OrganizationInvitationService(
            OrganizationNetworkKeyRepository networkKeyRepository,
            UserWorkspaceStateRepository userWorkspaceStateRepository,
            OrganizationMembersRepository organizationMembersRepository,
            UserAccountRepository userAccountRepository,
            RedisTemplate<String, Object> redisTemplate,
            JavaMailSender mailSender) {
        this(networkKeyRepository, userWorkspaceStateRepository, organizationMembersRepository,
                userAccountRepository, redisTemplate, mailSender, null, null, null);
    }

    public OrganizationInvitationService(
            OrganizationNetworkKeyRepository networkKeyRepository,
            UserWorkspaceStateRepository userWorkspaceStateRepository,
            OrganizationMembersRepository organizationMembersRepository,
            UserAccountRepository userAccountRepository,
            RedisTemplate<String, Object> redisTemplate,
            JavaMailSender mailSender,
            PasswordEncoder passwordEncoder,
            UserAccountService userAccountService) {
        this(networkKeyRepository, userWorkspaceStateRepository, organizationMembersRepository,
                userAccountRepository, redisTemplate, mailSender, passwordEncoder, userAccountService, null);
    }

    public OrganizationInvitationService(
            OrganizationNetworkKeyRepository networkKeyRepository,
            UserWorkspaceStateRepository userWorkspaceStateRepository,
            OrganizationMembersRepository organizationMembersRepository,
            UserAccountRepository userAccountRepository,
            RedisTemplate<String, Object> redisTemplate,
            JavaMailSender mailSender,
            PasswordEncoder passwordEncoder,
            UserAccountService userAccountService,
            NotificationService notificationService) {
        this(networkKeyRepository, userWorkspaceStateRepository, organizationMembersRepository,
                userAccountRepository, redisTemplate, mailSender, passwordEncoder,
                userAccountService, notificationService, null);
    }

    /**
     * Primary constructor used by Spring dependency injection.
     *
     * @param networkKeyRepository            repository for organization invitation keys
     * @param userWorkspaceStateRepository    repository for resolving the user's current workspace/organization
     * @param organizationMembersRepository   repository for organization membership records
     * @param userAccountRepository           repository for user accounts
     * @param redisTemplate                   Redis template used to evict cached principal data
     * @param mailSender                      optional mail sender for sending invitation emails
     * @param passwordEncoder                 optional password encoder used during invitee registration
     * @param userAccountService              optional service for initializing settings on newly registered accounts
     * @param notificationService             optional service for emitting user-level invitation notifications
     * @param organizationProfileImageService optional service for embedding organization logo in invitation emails
     */
    @Autowired
    public OrganizationInvitationService(
            OrganizationNetworkKeyRepository networkKeyRepository,
            UserWorkspaceStateRepository userWorkspaceStateRepository,
            OrganizationMembersRepository organizationMembersRepository,
            UserAccountRepository userAccountRepository,
            RedisTemplate<String, Object> redisTemplate,
            @Autowired(required = false) JavaMailSender mailSender,
            @Autowired(required = false) PasswordEncoder passwordEncoder,
            @Autowired(required = false) UserAccountService userAccountService,
            @Autowired(required = false) NotificationService notificationService,
            @Autowired(required = false) OrganizationProfileImageService organizationProfileImageService) {
        this.networkKeyRepository = networkKeyRepository;
        this.userWorkspaceStateRepository = userWorkspaceStateRepository;
        this.organizationMembersRepository = organizationMembersRepository;
        this.userAccountRepository = userAccountRepository;
        this.redisTemplate = redisTemplate;
        this.mailSender = mailSender;
        this.passwordEncoder = passwordEncoder;
        this.userAccountService = userAccountService;
        this.notificationService = notificationService;
        this.organizationProfileImageService = organizationProfileImageService;
    }

    /**
     * Creates a new 24-hour organization invitation for the specified email and role,
     * persists a pending membership and signed JWT invitation key, and optionally emails the invitee.
     *
     * @param request invitation payload containing the invitee email, role, and whether to send an email
     * @return the created invitation details, including the token, join link, and email delivery status
     * @throws IllegalArgumentException if the request is null, email/role is invalid, or the email is already in the organization
     * @throws EntityNotFoundException  if the current organization or authenticated inviter cannot be resolved
     */
    @Transactional
    public InvitationResponse createInvitation(CreateInvitationRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("Invitation request cannot be null.");
        }

        Organization currentOrg = userWorkspaceStateRepository.findCurrentOrganizationByPrincipal()
                .orElseThrow(() -> new EntityNotFoundException(OrganizationExceptions.NOT_FOUND_CURRENT_ORGANIZATION));

        UserAccount inviter = SecurityUtils.getPrincipal(UserAccount.class)
                .orElseThrow(() -> new EntityNotFoundException("No authenticated user found."));

        String normalizedEmail = request.inviteeEmail() != null ? request.inviteeEmail().trim().toLowerCase() : "";
        validateInviteeEmail(normalizedEmail);
        String normalizedRole = normalizeAndValidateRole(request.role());

        if (isEmailAlreadyPartOfOrganization(currentOrg.getId(), normalizedEmail, inviter)) {
            throw new IllegalArgumentException(
                    "User with email " + normalizedEmail + " is already a member of " + currentOrg.getDisplayName() + "."
            );
        }

        Date now = new Date();
        Date expirationDate = new Date(now.getTime() + INVITATION_DURATION_MS);
        LocalDateTime expiresAt = LocalDateTime.now().plusHours(24);

        Map<String, Object> claims = Map.of(
                "type", INVITATION_TOKEN_TYPE,
                "organizationId", currentOrg.getId().toString(),
                "organizationDisplayName", currentOrg.getDisplayName(),
                "organizationLegalName", currentOrg.getLegalName(),
                "inviteeEmail", normalizedEmail,
                "role", normalizedRole
        );

        String token = Jwts.builder()
                .claims(claims)
                .subject(normalizedEmail)
                .issuedAt(now)
                .expiration(expirationDate)
                .signWith(getSigningKey(), Jwts.SIG.HS256)
                .compact();

        OrganizationMembers pendingMember = new OrganizationMembers();
        pendingMember.setOrganization(currentOrg);
        pendingMember.setUser(null);
        pendingMember.setEmail(normalizedEmail);
        pendingMember.setRole(normalizedRole);
        pendingMember.setIsCreator(Boolean.FALSE);
        pendingMember.setIsInvited(Boolean.TRUE);
        pendingMember.setInvitationBy(inviter);
        pendingMember.setInvitationDate(LocalDate.now());
        pendingMember.setStatus(UserAccountStatusEn.PENDING.name());
        OrganizationMembers savedMember = organizationMembersRepository.save(pendingMember);

        OrganizationNetworkKey record = new OrganizationNetworkKey();
        record.setOrganization(currentOrg);
        record.setKeyType(OrganizationNetworkKey.TYPE_INVITATION);
        record.setName("Invitation: " + normalizedEmail);
        record.setNetworkKey(token);
        record.setExpiresAt(expiresAt);
        record.setOrganizationMember(savedMember);
        record.setIsActive(Boolean.TRUE);

        OrganizationNetworkKey saved = networkKeyRepository.save(record);
        String invitationLink = buildInvitationLink(token);

        boolean emailSent = false;
        if (request.sendEmail()) {
            emailSent = sendInvitationEmail(
                    normalizedEmail,
                    currentOrg,
                    normalizedRole,
                    invitationLink,
                    token
            );
        }

        if (notificationService != null) {
            userAccountRepository.findUserByEmailIgnoreCase(normalizedEmail)
                    .ifPresent(invitee -> notificationService.notifyUserInvitation(
                            invitee,
                            currentOrg.getId(),
                            currentOrg.getDisplayName(),
                            normalizedRole,
                            saved.getId()
                    ));
        }

        return toInvitationResponse(saved, currentOrg, savedMember, invitationLink, emailSent);
    }

    /**
     * Retrieves all active, non-expired invitations for the authenticated user's current organization.
     *
     * @return list of active {@link InvitationResponse} records for the current organization
     * @throws EntityNotFoundException if the current organization cannot be resolved
     */
    @Transactional(readOnly = true)
    public List<InvitationResponse> getOrganizationInvitations() {
        Organization currentOrg = userWorkspaceStateRepository.findCurrentOrganizationByPrincipal()
                .orElseThrow(() -> new EntityNotFoundException(OrganizationExceptions.NOT_FOUND_CURRENT_ORGANIZATION));

        LocalDateTime now = LocalDateTime.now();
        return networkKeyRepository.findActiveInvitationsByOrganizationId(currentOrg.getId())
                .stream()
                .filter(inv -> inv.getExpiresAt() == null || inv.getExpiresAt().isAfter(now))
                .map(inv -> toInvitationResponse(
                        inv,
                        inv.getOrganization(),
                        inv.getOrganizationMember(),
                        buildInvitationLink(inv.getNetworkKey()),
                        false))
                .toList();
    }

    /**
     * Revokes an invitation belonging to the current organization and deletes its associated
     * pending membership record if it has not yet been accepted.
     *
     * @param invitationId unique identifier of the invitation key to revoke
     * @throws IllegalArgumentException if {@code invitationId} is null
     * @throws EntityNotFoundException  if the current organization or matching invitation is not found
     */
    @Transactional
    public void revokeInvitation(UUID invitationId) {
        if (invitationId == null) {
            throw new IllegalArgumentException("Invitation ID cannot be null.");
        }
        Organization currentOrg = userWorkspaceStateRepository.findCurrentOrganizationByPrincipal()
                .orElseThrow(() -> new EntityNotFoundException(OrganizationExceptions.NOT_FOUND_CURRENT_ORGANIZATION));

        OrganizationNetworkKey invitation = networkKeyRepository.findByIdAndOrganizationId(invitationId, currentOrg.getId())
                .filter(k -> OrganizationNetworkKey.TYPE_INVITATION.equals(k.getKeyType()))
                .orElseThrow(() -> new EntityNotFoundException("Invitation not found with ID: " + invitationId));

        OrganizationMembers pendingMember = invitation.getOrganizationMember();
        networkKeyRepository.delete(invitation);
        if (pendingMember != null && UserAccountStatusEn.PENDING.name().equals(pendingMember.getStatus())) {
            organizationMembersRepository.delete(pendingMember);
        }
    }

    /**
     * Validates an invitation JWT token without mutating state, checking signature, token type,
     * database active status, expiration, existing organization membership, and whether a user account already exists.
     *
     * @param rawToken the raw invitation JWT string
     * @return verification result containing validity status, descriptive message, organization metadata, and account existence flag
     */
    @Transactional(readOnly = true)
    public VerifyInvitationResponse verifyInvitationToken(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            return new VerifyInvitationResponse(false, "Invitation token is required.", null, null, null, null, null, null);
        }

        String token = rawToken.trim();
        Claims claims;
        try {
            claims = parseInvitationClaims(token);
        } catch (ExpiredJwtException e) {
            return new VerifyInvitationResponse(false, "Invitation token has expired (24-hour limit).", null, null, null, null, null, null);
        } catch (JwtException | IllegalArgumentException e) {
            return new VerifyInvitationResponse(false, "Invalid invitation token.", null, null, null, null, null, null);
        }

        String tokenType = claims.get("type", String.class);
        if (!INVITATION_TOKEN_TYPE.equals(tokenType)) {
            return new VerifyInvitationResponse(false, "Token is not a valid organization invitation token.", null, null, null, null, null, null);
        }

        var recordOpt = networkKeyRepository.findByInvitationTokenAndIsActiveTrue(token);
        if (recordOpt.isEmpty()) {
            return new VerifyInvitationResponse(false, "Invitation token is invalid, revoked, or already used.", null, null, null, null, null, null);
        }

        OrganizationNetworkKey record = recordOpt.get();
        if (record.getExpiresAt() != null && record.getExpiresAt().isBefore(LocalDateTime.now())) {
            return new VerifyInvitationResponse(false, "Invitation token has expired.", null, null, null, null, null, null);
        }

        Organization org = record.getOrganization();
        OrganizationMembers member = record.getOrganizationMember();
        String inviteeEmail = claims.get("inviteeEmail", String.class);
        String role = claims.get("role", String.class);
        String resolvedEmail = inviteeEmail != null ? inviteeEmail : (member != null ? member.getEmail() : null);
        if (resolvedEmail != null && isEmailAlreadyPartOfOrganization(org.getId(), resolvedEmail.trim(), null)) {
            return new VerifyInvitationResponse(
                    false,
                    "User with email " + resolvedEmail + " is already a member of " + org.getDisplayName() + ".",
                    resolvedEmail,
                    org.getId(),
                    org.getDisplayName(),
                    org.getLegalName(),
                    role != null ? role : (member != null ? member.getRole() : null),
                    record.getExpiresAt(),
                    true
            );
        }
        boolean accountExists = resolvedEmail != null
                && userAccountRepository.findUserByEmailIgnoreCase(resolvedEmail.trim()).isPresent();
        String orgLogoDataUrl = resolveOrganizationLogoDataUrl(org);

        return new VerifyInvitationResponse(
                true,
                "Invitation token is valid.",
                resolvedEmail,
                org.getId(),
                org.getDisplayName(),
                org.getLegalName(),
                role != null ? role : (member != null ? member.getRole() : null),
                record.getExpiresAt(),
                accountExists,
                orgLogoDataUrl
        );
    }

    private String resolveOrganizationLogoDataUrl(Organization organization) {
        if (organizationProfileImageService == null || organization == null) {
            return null;
        }
        return organizationProfileImageService.downloadOptional(organization)
                .filter(img -> img.content() != null && img.content().length > 0)
                .map(img -> {
                    String contentType = img.contentType() != null && !img.contentType().isBlank()
                            ? img.contentType()
                            : "image/png";
                    return "data:" + contentType + ";base64," + Base64.getEncoder().encodeToString(img.content());
                })
                .orElse(null);
    }

    /**
     * Accepts an organization invitation on behalf of the currently authenticated user.
     * Activates the membership, updates the user's role and active workspace, deactivates the invitation token,
     * and evicts the cached principal in Redis.
     *
     * @param rawToken the raw invitation JWT string
     * @return response summarizing the joined organization and assigned role
     * @throws IllegalArgumentException if the token is missing, invalid, expired, mismatched with the user's email, or already a member
     * @throws EntityNotFoundException  if no authenticated user or matching user account is found
     */
    @Transactional
    public AcceptInvitationResponse acceptInvitation(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            throw new IllegalArgumentException("Invitation token is required.");
        }

        String token = rawToken.trim();
        Claims claims;
        try {
            claims = parseInvitationClaims(token);
        } catch (ExpiredJwtException e) {
            throw new IllegalArgumentException("Invitation token has expired.");
        } catch (JwtException e) {
            throw new IllegalArgumentException("Invalid invitation token.");
        }

        if (!INVITATION_TOKEN_TYPE.equals(claims.get("type", String.class))) {
            throw new IllegalArgumentException("Token is not a valid organization invitation.");
        }

        OrganizationNetworkKey invitation = networkKeyRepository.findByInvitationTokenAndIsActiveTrue(token)
                .orElseThrow(() -> new IllegalArgumentException("Invitation token is invalid, revoked, or already used."));

        if (invitation.getExpiresAt() != null && invitation.getExpiresAt().isBefore(LocalDateTime.now())) {
            invitation.setIsActive(Boolean.FALSE);
            networkKeyRepository.save(invitation);
            throw new IllegalArgumentException("Invitation token has expired.");
        }

        UserAccount authenticatedUser = SecurityUtils.getPrincipal(UserAccount.class)
                .orElseThrow(() -> new EntityNotFoundException("No authenticated user found."));

        UserAccount user = userAccountRepository.findById(authenticatedUser.getUserId())
                .orElseThrow(() -> new EntityNotFoundException("Authenticated user account not found."));

        String inviteeEmail = claims.get("inviteeEmail", String.class);
        if (inviteeEmail == null || !user.getEmail().equalsIgnoreCase(inviteeEmail)) {
            throw new IllegalArgumentException("This invitation was issued for " + inviteeEmail + " and cannot be accepted by " + user.getEmail() + ".");
        }

        Organization organization = invitation.getOrganization();
        if (organizationMembersRepository.isUserMemberOfOrganization(organization.getId(), user.getUserId())
                || isEmailAlreadyPartOfOrganization(organization.getId(), inviteeEmail, null)) {
            invitation.setIsActive(Boolean.FALSE);
            networkKeyRepository.save(invitation);
            throw new IllegalArgumentException(
                    "User with email " + inviteeEmail + " is already a member of " + organization.getDisplayName() + "."
            );
        }
        OrganizationMembers memberRecord = invitation.getOrganizationMember();
        String role = normalizeAndValidateRole(
                claims.get("role", String.class) != null
                        ? claims.get("role", String.class)
                        : (memberRecord != null ? memberRecord.getRole() : null)
        );

        boolean alreadyMember = organizationMembersRepository.isUserMemberOfOrganization(organization.getId(), user.getUserId());
        if (!alreadyMember) {
            OrganizationMembers member = memberRecord != null ? memberRecord : new OrganizationMembers();
            member.setOrganization(organization);
            member.setUser(user);
            member.setEmail(inviteeEmail);
            member.setRole(role);
            member.setIsCreator(Boolean.FALSE);
            member.setIsInvited(Boolean.TRUE);
            if (member.getInvitationDate() == null) {
                member.setInvitationDate(invitation.getCreatedAt() != null
                        ? invitation.getCreatedAt().toLocalDate()
                        : LocalDate.now());
            }
            member.setStatus(UserAccountStatusEn.ACTIVE.name());
            member.setDateJoined(LocalDate.now());
            member.setDateUpdated(LocalDate.now());
            organizationMembersRepository.save(member);
        }

        user.setPartOfOrganization(true);
        user.setRoles(OrganizationPrivilege.ROLE_USER);
        userAccountRepository.save(user);

        UserWorkspaceState workspace = userWorkspaceStateRepository.findByUser(user)
                .orElseGet(() -> new UserWorkspaceState(user, organization));
        workspace.setCurrentOrganization(organization);
        workspace.setLastActiveAt(OffsetDateTime.now());
        userWorkspaceStateRepository.save(workspace);

        invitation.setIsActive(Boolean.FALSE);
        networkKeyRepository.save(invitation);

        try {
            if (redisTemplate != null) {
                redisTemplate.delete(RedisKeys.getPrincipalKey(user.getUserId()));
                redisTemplate.delete(RedisKeys.getOrgMemberRoleKey(user.getUserId(), organization.getId()));
            }
        } catch (Exception e) {
            logger.warn("Failed to evict principal cache after accepting invitation: {}", e.getMessage());
        }

        return new AcceptInvitationResponse(
                organization.getId(),
                organization.getDisplayName(),
                organization.getLegalName(),
                role,
                "Successfully joined " + organization.getDisplayName() + " as " + role + "."
        );
    }

    /**
     * Registers (or completes an unenabled) user account for an invited email address and immediately
     * accepts the organization invitation, returning fresh access and refresh JWTs.
     *
     * @param request registration details paired with the invitation token
     * @return response containing joined organization details along with newly issued access and refresh tokens
     * @throws IllegalArgumentException if the token is invalid/expired, email mismatches, an active account already exists, or user is already a member
     */
    @Transactional
    public AcceptInvitationResponse registerAndAcceptInvitation(RegisterAndAcceptInvitationRequest request) {
        if (request == null || request.token() == null || request.token().isBlank()) {
            throw new IllegalArgumentException("Invitation token is required.");
        }

        String token = request.token().trim();
        Claims claims;
        try {
            claims = parseInvitationClaims(token);
        } catch (ExpiredJwtException e) {
            throw new IllegalArgumentException("Invitation token has expired.");
        } catch (JwtException e) {
            throw new IllegalArgumentException("Invalid invitation token.");
        }

        if (!INVITATION_TOKEN_TYPE.equals(claims.get("type", String.class))) {
            throw new IllegalArgumentException("Token is not a valid organization invitation.");
        }

        OrganizationNetworkKey invitation = networkKeyRepository.findByInvitationTokenAndIsActiveTrue(token)
                .orElseThrow(() -> new IllegalArgumentException("Invitation token is invalid, revoked, or already used."));

        if (invitation.getExpiresAt() != null && invitation.getExpiresAt().isBefore(LocalDateTime.now())) {
            invitation.setIsActive(Boolean.FALSE);
            networkKeyRepository.save(invitation);
            throw new IllegalArgumentException("Invitation token has expired.");
        }

        OrganizationMembers memberRecord = invitation.getOrganizationMember();
        String inviteeEmail = claims.get("inviteeEmail", String.class);
        if ((inviteeEmail == null || inviteeEmail.isBlank()) && memberRecord != null) {
            inviteeEmail = memberRecord.getEmail();
        }
        if (inviteeEmail == null || !request.email().trim().equalsIgnoreCase(inviteeEmail.trim())) {
            throw new IllegalArgumentException("Email does not match the invited email address (" + inviteeEmail + ").");
        }

        String normalizedEmail = inviteeEmail.trim().toLowerCase();
        var existingUserOpt = userAccountRepository.findUserByEmailIgnoreCase(normalizedEmail);
        if (existingUserOpt.isPresent() && existingUserOpt.get().isEnabled()) {
            throw new IllegalArgumentException("An active MERRA account already exists for " + normalizedEmail + ". Please sign in to accept this invitation.");
        }

        Organization organization = invitation.getOrganization();
        if (isEmailAlreadyPartOfOrganization(organization.getId(), normalizedEmail, null)) {
            invitation.setIsActive(Boolean.FALSE);
            networkKeyRepository.save(invitation);
            throw new IllegalArgumentException(
                    "User with email " + normalizedEmail + " is already a member of " + organization.getDisplayName() + "."
            );
        }
        String role = normalizeAndValidateRole(
                claims.get("role", String.class) != null
                        ? claims.get("role", String.class)
                        : (memberRecord != null ? memberRecord.getRole() : null)
        );

        String encodedPassword = passwordEncoder != null
                ? passwordEncoder.encode(request.password())
                : request.password();

        UserAccount user = existingUserOpt.orElseGet(() -> new UserAccount(normalizedEmail, encodedPassword));
        user.setEmail(normalizedEmail);
        user.setAccountPassword(encodedPassword);
        user.setFirstName(request.firstName().trim());
        user.setLastName(request.lastName().trim());
        user.setGender(request.gender().trim().toLowerCase());
        user.setIsEnabled(false);
        user.setVerificationToken(null);
        user.setPartOfOrganization(true);
        user.setRoles(OrganizationPrivilege.ROLE_USER);
        UserAccount savedUser = userAccountRepository.save(user);

        if (existingUserOpt.isEmpty() && userAccountService != null) {
            userAccountService.createUserAccountSetting(savedUser);
        }

        boolean alreadyMember = organizationMembersRepository.isUserMemberOfOrganization(organization.getId(), savedUser.getUserId());
        if (!alreadyMember) {
            OrganizationMembers member = memberRecord != null ? memberRecord : new OrganizationMembers();
            member.setOrganization(organization);
            member.setUser(savedUser);
            member.setEmail(normalizedEmail);
            member.setRole(role);
            member.setIsCreator(Boolean.FALSE);
            member.setIsInvited(Boolean.TRUE);
            if (member.getInvitationDate() == null) {
                member.setInvitationDate(invitation.getCreatedAt() != null
                        ? invitation.getCreatedAt().toLocalDate()
                        : LocalDate.now());
            }
            member.setStatus(UserAccountStatusEn.ACTIVE.name());
            member.setDateJoined(LocalDate.now());
            member.setDateUpdated(LocalDate.now());
            organizationMembersRepository.save(member);
        }

        UserWorkspaceState workspace = userWorkspaceStateRepository.findByUser(savedUser)
                .orElseGet(() -> new UserWorkspaceState(savedUser, organization));
        workspace.setCurrentOrganization(organization);
        workspace.setLastActiveAt(OffsetDateTime.now());
        userWorkspaceStateRepository.save(workspace);

        invitation.setIsActive(Boolean.FALSE);
        networkKeyRepository.save(invitation);

        try {
            if (redisTemplate != null) {
                redisTemplate.delete(RedisKeys.getPrincipalKey(savedUser.getUserId()));
                redisTemplate.delete(RedisKeys.getOrgMemberRoleKey(savedUser.getUserId(), organization.getId()));
            }
        } catch (Exception e) {
            logger.warn("Failed to evict principal cache after registering and accepting invitation: {}", e.getMessage());
        }

        String accessToken = generateAuthJwtToken(savedUser.getEmail(), savedUser.getRoles(), accessTokenDuration, false);
        String refreshToken = generateAuthJwtToken(savedUser.getEmail(), savedUser.getRoles(), refreshTokenDuration, true);

        return new AcceptInvitationResponse(
                organization.getId(),
                organization.getDisplayName(),
                organization.getLegalName(),
                role,
                "Account created and joined " + organization.getDisplayName() + " as " + role + ".",
                accessToken,
                refreshToken
        );
    }

    /**
     * Generates a signed HS256 authentication JWT (access or refresh token) for a newly registered user.
     * If {@code isRefreshToken} is true and {@code duration <= 365}, {@code duration} is interpreted as days.
     *
     * @param userEmail      email address set as the JWT subject
     * @param role           user role claim (defaults to {@code ROLE_USER} if null)
     * @param duration       token lifetime in milliseconds (or days when {@code isRefreshToken} is true and {@code duration <= 365})
     * @param isRefreshToken whether the token is a refresh token
     * @return compact signed JWT string
     */
    private String generateAuthJwtToken(String userEmail, String role, long duration, boolean isRefreshToken) {
        long durationMs = (isRefreshToken && duration <= 365)
                ? duration * 24L * 60 * 60 * 1000L
                : duration;
        Date now = new Date();
        Date exp = new Date(now.getTime() + durationMs);
        return Jwts.builder()
                .claims(Map.of("role", role != null ? role : OrganizationPrivilege.ROLE_USER))
                .subject(userEmail)
                .issuedAt(now)
                .expiration(exp)
                .signWith(getSigningKey(), Jwts.SIG.HS256)
                .compact();
    }

    /**
     * Validates an invitee email address for strict syntax, common provider domain typos,
     * and valid DNS mail/host records for non-well-known domains.
     *
     * @param email normalized email address to validate
     * @throws IllegalArgumentException if the email format is invalid, a likely domain typo is detected, or DNS records are missing
     */
    private void validateInviteeEmail(String email) {
        if (email == null || email.isBlank() || !STRICT_EMAIL_PATTERN.matcher(email).matches()) {
            throw new IllegalArgumentException("Please enter a valid email address.");
        }
        int atIdx = email.lastIndexOf('@');
        String localPart = email.substring(0, atIdx);
        String domain = email.substring(atIdx + 1).toLowerCase();

        if (localPart.startsWith(".") || localPart.endsWith(".") || localPart.contains("..") || domain.contains("..")) {
            throw new IllegalArgumentException("Please enter a valid email address.");
        }

        String suggestedDomain = findMisspelledProviderSuggestion(domain);
        if (suggestedDomain != null) {
            throw new IllegalArgumentException(
                    "Invalid email domain \"@" + domain + "\". Did you mean \"" + localPart + "@" + suggestedDomain + "\"?"
            );
        }

        if (!TEST_SAFE_DOMAINS.contains(domain) && !KNOWN_EMAIL_DOMAINS.contains(domain) && !hasValidMailDnsRecord(domain)) {
            throw new IllegalArgumentException(
                    "The email domain \"@" + domain + "\" does not exist or cannot receive emails. Please check the email address."
            );
        }
    }

    /**
     * Checks whether an unrecognized email domain closely resembles a well-known email provider
     * (via repeated-character collapsing or a Levenshtein distance of 1-2) and returns the suggested domain.
     *
     * @param domain lowercase email domain to inspect
     * @return the suggested provider domain, or {@code null} if no close typo match is found
     */
    private String findMisspelledProviderSuggestion(String domain) {
        if (KNOWN_EMAIL_DOMAINS.contains(domain) || TEST_SAFE_DOMAINS.contains(domain)) {
            return null;
        }
        String collapsed = domain.replaceAll("(.)\\1+", "$1");
        for (String known : KNOWN_EMAIL_DOMAINS) {
            String knownCollapsed = known.replaceAll("(.)\\1+", "$1");
            if (collapsed.equals(knownCollapsed)) {
                return known;
            }
            int dist = levenshteinDistance(domain, known);
            if (dist >= 1 && dist <= 2) {
                return known;
            }
        }
        return null;
    }

    /**
     * Computes the Levenshtein edit distance between two strings.
     *
     * @param a first string
     * @param b second string
     * @return minimum number of single-character insertions, deletions, or substitutions required to transform {@code a} into {@code b}
     */
    private int levenshteinDistance(String a, String b) {
        int[][] dp = new int[a.length() + 1][b.length() + 1];
        for (int i = 0; i <= a.length(); i++) {
            dp[i][0] = i;
        }
        for (int j = 0; j <= b.length(); j++) {
            dp[0][j] = j;
        }
        for (int i = 1; i <= a.length(); i++) {
            for (int j = 1; j <= b.length(); j++) {
                int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                dp[i][j] = Math.min(
                        Math.min(dp[i - 1][j] + 1, dp[i][j - 1] + 1),
                        dp[i - 1][j - 1] + cost
                );
            }
        }
        return dp[a.length()][b.length()];
    }

    /**
     * Performs a JNDI DNS lookup for MX, A, or AAAA records to verify that a domain exists and can receive mail.
     *
     * @param domain domain name to query
     * @return {@code true} if at least one MX, A, or AAAA record is present; {@code false} otherwise
     */
    private boolean hasValidMailDnsRecord(String domain) {
        Hashtable<String, String> env = new Hashtable<>();
        env.put("java.naming.factory.initial", "com.sun.jndi.dns.DnsContextFactory");
        env.put("com.sun.jndi.dns.timeout.initial", "2000");
        env.put("com.sun.jndi.dns.timeout.retries", "1");
        try {
            DirContext ictx = new InitialDirContext(env);
            Attributes attrs = ictx.getAttributes(domain, new String[]{"MX", "A", "AAAA"});
            Attribute mx = attrs.get("MX");
            if (mx != null && mx.size() > 0) {
                return true;
            }
            Attribute a = attrs.get("A");
            if (a != null && a.size() > 0) {
                return true;
            }
            Attribute aaaa = attrs.get("AAAA");
            return aaaa != null && aaaa.size() > 0;
        } catch (NamingException e) {
            return false;
        }
    }

    /**
     * Checks whether the given email already belongs to the target organization, either as the inviter,
     * as an existing member email, or via a registered user account linked to the organization.
     *
     * @param organizationId  target organization ID
     * @param normalizedEmail lowercase, trimmed email address to check
     * @param inviter         optional inviter account to prevent self-invitation
     * @return {@code true} if the email is already associated with the organization; {@code false} otherwise
     */
    private boolean isEmailAlreadyPartOfOrganization(UUID organizationId, String normalizedEmail, UserAccount inviter) {
        if (organizationId == null || normalizedEmail == null || normalizedEmail.isBlank()) {
            return false;
        }
        if (inviter != null && inviter.getEmail() != null && inviter.getEmail().trim().equalsIgnoreCase(normalizedEmail)) {
            return true;
        }
        if (organizationMembersRepository.isEmailMemberOfOrganization(organizationId, normalizedEmail)) {
            return true;
        }
        return userAccountRepository.findUserByEmailIgnoreCase(normalizedEmail)
                .filter(u -> u.getUserId() != null)
                .map(u -> organizationMembersRepository.isUserMemberOfOrganization(organizationId, u.getUserId()))
                .orElse(false);
    }

    /**
     * Normalizes a role string (trimming, uppercasing, and stripping any {@code ROLE_} prefix)
     * and verifies that it is one of the allowed organization invitation roles.
     *
     * @param role raw role string
     * @return normalized role name
     * @throws IllegalArgumentException if the role is blank or not in {@link #ALLOWED_ROLES}
     */
    private String normalizeAndValidateRole(String role) {
        if (role == null || role.isBlank()) {
            throw new IllegalArgumentException("Role cannot be blank.");
        }
        String normalized = OrganizationRole.fromString(role).name();
        if (!ALLOWED_ROLES.contains(normalized)) {
            throw new IllegalArgumentException("Unsupported invitation role: " + role);
        }
        return normalized;
    }

    /**
     * Verifies the signature and expiration of an invitation JWT and extracts its claims payload.
     *
     * @param token compact JWT string
     * @return parsed JWT {@link Claims}
     */
    private Claims parseInvitationClaims(String token) {
        return Jwts.parser()
                .verifyWith(getSigningKey())
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }

    /**
     * Decodes the Base64-encoded {@code jwtSecret} into an HMAC-SHA {@link SecretKey} for signing and verifying JWTs.
     *
     * @return HMAC-SHA signing key
     */
    private SecretKey getSigningKey() {
        byte[] keyBytes = Decoders.BASE64.decode(jwtSecret);
        return Keys.hmacShaKeyFor(keyBytes);
    }

    /**
     * Constructs the frontend URL for joining an organization with the given invitation token as a query parameter.
     *
     * @param token invitation JWT token
     * @return full join-organization URL, or an empty string if {@code token} is null or blank
     */
    private String buildInvitationLink(String token) {
        if (token == null || token.isBlank()) {
            return "";
        }
        return UriComponentsBuilder.fromUriString(frontendUrl)
                .path("/join-organization")
                .queryParam("token", token)
                .toUriString();
    }

    /**
     * Renders and sends the HTML organization invitation email containing the Merra SVG logo,
     * organization profile logo/name header (matching the frontend top navbar), invitation summary,
     * assigned role, join link, and fallback invitation token.
     *
     * @param toEmail        recipient email address
     * @param organization   target organization entity
     * @param role           invited role name
     * @param invitationLink direct frontend URL to accept the invitation
     * @param token          raw invitation JWT token for manual entry
     * @return {@code true} if the email was sent successfully; {@code false} if {@code mailSender} is unconfigured or sending failed
     */
    private boolean sendInvitationEmail(
            String toEmail,
            Organization organization,
            String role,
            String invitationLink,
            String token) {
        if (mailSender == null) {
            logger.warn("JavaMailSender is not configured; skipping invitation email to {}", toEmail);
            return false;
        }
        try {
            String rawDisplayName = organization.getDisplayName() != null && !organization.getDisplayName().isBlank()
                    ? organization.getDisplayName().trim()
                    : "Organization";
            String rawLegalName = organization.getLegalName() != null && !organization.getLegalName().isBlank()
                    ? organization.getLegalName().trim()
                    : rawDisplayName;

            String displayName = HtmlUtils.htmlEscape(rawDisplayName);
            String legalName = HtmlUtils.htmlEscape(rawLegalName);
            String roleLabel = HtmlUtils.htmlEscape(formatInvitationRoleLabel(role));
            String safeLink = HtmlUtils.htmlEscape(invitationLink);
            String safeToken = HtmlUtils.htmlEscape(token);
            String orgInitial = HtmlUtils.htmlEscape(rawDisplayName.substring(0, 1).toUpperCase());

            ClassPathResource merraLogoResource = new ClassPathResource("email/merra-logo.svg");
            boolean hasMerraLogo = merraLogoResource.exists();

            Optional<OrganizationProfileImageService.ProfileImage> orgLogoOpt =
                    organizationProfileImageService != null
                            ? organizationProfileImageService.downloadOptional(organization)
                            : Optional.empty();
            boolean hasOrgLogo = orgLogoOpt.isPresent()
                    && orgLogoOpt.get().content() != null
                    && orgLogoOpt.get().content().length > 0;

            String merraBrandMarkup = hasMerraLogo
                    ? "<img src=\"cid:merra-logo\" alt=\"MERRA\" height=\"26\" style=\"display:block;height:26px;width:auto;border:0;\" />"
                    : "<span style=\"color:#145A32;font-size:20px;font-weight:800;letter-spacing:1.2px;font-family:Inter,'Segoe UI',Arial,sans-serif;\">MERRA</span>";

            String orgAvatarMarkup = hasOrgLogo
                    ? "<img src=\"cid:org-logo\" alt=\"" + displayName + "\" width=\"28\" height=\"28\" style=\"display:block;width:28px;height:28px;object-fit:cover;border-radius:4px;border:1px solid #e2e8f0;background:#ffffff;\" />"
                    : "<div style=\"width:28px;height:28px;line-height:28px;text-align:center;background:#689D4B;color:#ffffff;font-weight:700;font-size:13px;border-radius:4px;\">" + orgInitial + "</div>";

            String subject = "You're invited to join " + rawDisplayName + " on MERRA";
            String html = """
                    <!DOCTYPE html>
                    <html lang="en">
                    <head><meta charset="UTF-8" /></head>
                    <body style="margin:0;padding:0;background-color:#f8fafc;font-family:Inter,-apple-system,BlinkMacSystemFont,'Segoe UI',Roboto,Helvetica,Arial,sans-serif;color:#1e293b;">
                      <table role="presentation" width="100%%" cellspacing="0" cellpadding="0" border="0" style="background-color:#f8fafc;padding:32px 16px;">
                        <tr>
                          <td align="center">
                            <table role="presentation" width="600" cellspacing="0" cellpadding="0" border="0" style="max-width:600px;width:100%%;background-color:#ffffff;border:1px solid #e2e8f0;border-top:4px solid #689D4B;">
                              <!-- Top Navbar-Style Header: Merra SVG Logo | Org Logo + Org Name -->
                              <tr>
                                <td style="background-color:#f8fafc;padding:18px 28px;border-bottom:1px solid #e2e8f0;">
                                  <table role="presentation" width="100%%" cellspacing="0" cellpadding="0" border="0">
                                    <tr>
                                      <td valign="middle">
                                        <table role="presentation" cellspacing="0" cellpadding="0" border="0">
                                          <tr>
                                            <td valign="middle" style="padding-right:14px;">
                                              %1$s
                                            </td>
                                            <td valign="middle" style="padding-right:14px;">
                                              <div style="width:1px;height:24px;background-color:#cbd5e1;"></div>
                                            </td>
                                            <td valign="middle" style="padding-right:9px;">
                                              %2$s
                                            </td>
                                            <td valign="middle" style="font-size:14px;font-weight:700;color:#0f172a;letter-spacing:-0.01em;">
                                              %3$s
                                            </td>
                                          </tr>
                                        </table>
                                      </td>
                                      <td align="right" valign="middle">
                                        <span style="display:inline-block;background-color:#f4f8f1;border:1px solid #c8e6c9;color:#2e7d32;font-size:11px;font-weight:700;letter-spacing:0.04em;text-transform:uppercase;padding:4px 10px;">
                                          Invitation
                                        </span>
                                      </td>
                                    </tr>
                                  </table>
                                </td>
                              </tr>

                              <!-- Main Body -->
                              <tr>
                                <td style="padding:32px 32px 28px 32px;">
                                  <h1 style="margin:0 0 10px 0;color:#0f172a;font-size:22px;font-weight:700;letter-spacing:-0.015em;line-height:1.3;">
                                    You're invited to join %3$s
                                  </h1>
                                  <p style="margin:0 0 24px 0;color:#475569;font-size:14px;line-height:1.65;">
                                    Hello, you have been invited to collaborate with <strong style="color:#0f172a;">%3$s</strong> on the MERRA Accounting Platform.
                                    Review your invitation details below and accept to get started.
                                  </p>

                                  <!-- Structured Details Card -->
                                  <table role="presentation" width="100%%" cellspacing="0" cellpadding="0" border="0" style="border:1px solid #e2e8f0;margin:0 0 26px 0;font-size:13px;">
                                    <tr>
                                      <td colspan="2" style="background-color:#f8fafc;padding:10px 16px;border-bottom:1px solid #e2e8f0;color:#64748b;font-size:11px;font-weight:700;text-transform:uppercase;letter-spacing:0.06em;">
                                        Invitation Details
                                      </td>
                                    </tr>
                                    <tr>
                                      <td style="padding:11px 16px;background-color:#ffffff;color:#64748b;font-weight:500;width:38%%;border-bottom:1px solid #f1f5f9;">Organization</td>
                                      <td style="padding:11px 16px;background-color:#ffffff;color:#0f172a;font-weight:600;border-bottom:1px solid #f1f5f9;">%3$s</td>
                                    </tr>
                                    <tr>
                                      <td style="padding:11px 16px;background-color:#ffffff;color:#64748b;font-weight:500;border-bottom:1px solid #f1f5f9;">Legal Name</td>
                                      <td style="padding:11px 16px;background-color:#ffffff;color:#0f172a;font-weight:600;border-bottom:1px solid #f1f5f9;">%4$s</td>
                                    </tr>
                                    <tr>
                                      <td style="padding:11px 16px;background-color:#ffffff;color:#64748b;font-weight:500;border-bottom:1px solid #f1f5f9;">Assigned Role</td>
                                      <td style="padding:11px 16px;background-color:#ffffff;border-bottom:1px solid #f1f5f9;">
                                        <span style="display:inline-block;background-color:#f4f8f1;border:1px solid #c8e6c9;color:#2e7d32;font-size:12px;font-weight:700;padding:3px 9px;">%5$s</span>
                                      </td>
                                    </tr>
                                    <tr>
                                      <td style="padding:11px 16px;background-color:#ffffff;color:#64748b;font-weight:500;">Expiration</td>
                                      <td style="padding:11px 16px;background-color:#ffffff;color:#0f172a;font-weight:600;">24 hours after this email was sent</td>
                                    </tr>
                                  </table>

                                  <!-- Primary CTA Button -->
                                  <table role="presentation" width="100%%" cellspacing="0" cellpadding="0" border="0" style="margin:0 0 28px 0;">
                                    <tr>
                                      <td align="center">
                                        <a href="%6$s" style="display:inline-block;background-color:#689D4B;color:#ffffff;text-decoration:none;font-weight:600;font-size:14px;letter-spacing:0.01em;padding:12px 30px;border:1px solid #689D4B;">
                                          Accept Invitation
                                        </a>
                                      </td>
                                    </tr>
                                  </table>

                                  <!-- Manual Token Fallback -->
                                  <div style="margin:0 0 22px 0;padding:14px 16px;background-color:#f8fafc;border:1px solid #e2e8f0;border-left:3px solid #689D4B;">
                                    <div style="color:#334155;font-size:12px;font-weight:600;margin-bottom:8px;">
                                      Button not working? Go to <strong>Enter Invitation Token</strong> in MERRA and paste this token:
                                    </div>
                                    <div style="background-color:#ffffff;border:1px solid #cbd5e1;padding:10px 12px;font-family:ui-monospace,SFMono-Regular,Menlo,Monaco,Consolas,monospace;font-size:11.5px;line-height:1.5;word-break:break-all;color:#0f172a;">
                                      %7$s
                                    </div>
                                  </div>

                                  <!-- Security Notice -->
                                  <div style="margin:0 0 22px 0;padding:14px 16px;background-color:#fffbeb;border:1px solid #fcd34d;border-left:4px solid #f59e0b;">
                                    <div style="color:#92400e;font-size:13px;font-weight:700;margin-bottom:5px;">Keep your token private</div>
                                    <div style="color:#78350f;font-size:12.5px;line-height:1.6;">
                                      This invitation token is personal and grants access to <strong style="color:#92400e;">%3$s</strong>.
                                      <strong>Do not share it with anyone</strong>, including colleagues or MERRA support.
                                      MERRA will never ask you for this token by phone, chat, or email.
                                    </div>
                                  </div>

                                  <p style="margin:0;color:#64748b;font-size:12.5px;line-height:1.6;">
                                    Didn't expect this invitation? You can safely ignore this email and no changes will be made.
                                    If the invitation expires, ask an organization administrator to send a new one.
                                  </p>
                                </td>
                              </tr>

                              <!-- Footer -->
                              <tr>
                                <td style="padding:16px 28px;background-color:#f8fafc;border-top:1px solid #e2e8f0;color:#94a3b8;font-size:11.5px;text-align:center;">
                                  Sent on behalf of <strong style="color:#64748b;">%3$s</strong> via MERRA Accounting Platform &bull; Automated message, please do not reply.
                                </td>
                              </tr>
                            </table>
                          </td>
                        </tr>
                      </table>
                    </body>
                    </html>
                    """.formatted(
                    merraBrandMarkup,
                    orgAvatarMarkup,
                    displayName,
                    legalName,
                    roleLabel,
                    safeLink,
                    safeToken
            );

            MimeMessage mimeMessage = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(mimeMessage, true, "UTF-8");
            helper.setTo(toEmail);
            helper.setFrom(emailFrom);
            helper.setSubject(subject);
            helper.setText(html, true);

            if (hasMerraLogo) {
                helper.addInline("merra-logo", merraLogoResource, "image/svg+xml");
            }
            if (hasOrgLogo) {
                OrganizationProfileImageService.ProfileImage orgLogo = orgLogoOpt.get();
                String contentType = orgLogo.contentType() != null && !orgLogo.contentType().isBlank()
                        ? orgLogo.contentType()
                        : "image/png";
                helper.addInline("org-logo", new ByteArrayResource(orgLogo.content()), contentType);
            }

            mailSender.send(mimeMessage);
            return true;
        } catch (MessagingException | MailException e) {
            logger.error("Failed to send invitation email to {}: {}", toEmail, e.getMessage());
            return false;
        }
    }

    private String formatInvitationRoleLabel(String role) {
        if (role == null || role.isBlank()) {
            return "Member";
        }
        return OrganizationRole.fromStringOptional(role)
                .map(OrganizationRole::getDisplayName)
                .orElse(role);
    }

    /**
     * Maps an {@link OrganizationNetworkKey} invitation record and its related entities into an {@link InvitationResponse} DTO.
     *
     * @param k              persisted invitation network key entity
     * @param org            target organization entity
     * @param member         associated pending organization member entity (may be {@code null})
     * @param invitationLink frontend join URL for the invitation
     * @param emailSent      whether an invitation email was dispatched
     * @return populated {@link InvitationResponse}
     */
    private InvitationResponse toInvitationResponse(
            OrganizationNetworkKey k,
            Organization org,
            OrganizationMembers member,
            String invitationLink,
            boolean emailSent) {
        return new InvitationResponse(
                k.getId(),
                org.getId(),
                org.getDisplayName(),
                org.getLegalName(),
                member != null ? member.getEmail() : null,
                member != null ? member.getRole() : null,
                k.getNetworkKey(),
                invitationLink,
                emailSent,
                Boolean.TRUE.equals(k.getIsActive()),
                k.getExpiresAt(),
                k.getCreatedAt()
        );
    }
}
