package org.merra.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.merra.dto.UserProfileImageResponse;
import org.merra.entities.UserAccount;
import org.merra.repositories.UserAccountRepository;
import org.merra.services.UserProfileImageService;
import org.merra.utilities.RedisKeys;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import jakarta.persistence.EntityNotFoundException;
import software.amazon.awssdk.core.ResponseBytes;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.CreateBucketRequest;
import software.amazon.awssdk.services.s3.model.DeleteBucketRequest;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.HeadBucketRequest;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

class SeaweedFsStorageIntegrationTest extends AbstractIntegrationTest {

	/** Minimal valid 1x1 transparent PNG. */
	private static final byte[] SAMPLE_PNG_1 = HexFormat.of().parseHex(
			"89504e470d0a1a0a0000000d49484452000000010000000108060000001f15c489"
					+ "0000000a49444154789c63000100000500010d0a2db40000000049454e44ae426082");

	/** Distinct second valid 1x1 PNG payload to verify replacement & old-object deletion. */
	private static final byte[] SAMPLE_PNG_2 = HexFormat.of().parseHex(
			"89504e470d0a1a0a0000000d4948445200000001000000010802000000907753de"
					+ "0000000c49444154789c63f8cfc000000301010018dd8db00000000049454e44ae426082");

	@Autowired
	private S3Client s3Client;

	@Autowired
	private UserProfileImageService userProfileImageService;

	@Autowired
	private UserAccountRepository userAccountRepository;

	@Autowired
	private RedisTemplate<String, Object> redisTemplate;

	@Value("${app.storage.user-bucket}")
	private String userBucket;

	@AfterEach
	void clearSecurityContext() {
		SecurityContextHolder.clearContext();
	}

	@Test
	@DisplayName("S3Client executes bucket creation, put, get, and delete operations against SeaweedFS")
	void s3ClientPerformsBucketAndObjectLifecycleAgainstSeaweedFs() {
		assertThat(SEAWEEDFS.isRunning()).isTrue();

		String bucket = "seaweed-it-" + UUID.randomUUID().toString().substring(0, 8);
		String key = "invoices/2026/inv-001.txt";
		byte[] expectedBytes = "Merra Accounting SeaweedFS S3 Test Payload".getBytes(StandardCharsets.UTF_8);

		s3Client.createBucket(CreateBucketRequest.builder().bucket(bucket).build());
		try {
			s3Client.headBucket(HeadBucketRequest.builder().bucket(bucket).build());

			s3Client.putObject(
					PutObjectRequest.builder()
							.bucket(bucket)
							.key(key)
							.contentType("text/plain")
							.build(),
					RequestBody.fromBytes(expectedBytes));

			ResponseBytes<GetObjectResponse> fetched = s3Client.getObjectAsBytes(
					GetObjectRequest.builder().bucket(bucket).key(key).build());
			assertThat(fetched.asByteArray()).isEqualTo(expectedBytes);
			assertThat(fetched.response().contentType()).startsWith("text/plain");

			s3Client.deleteObject(DeleteObjectRequest.builder().bucket(bucket).key(key).build());

			assertThatThrownBy(() -> s3Client.getObjectAsBytes(
					GetObjectRequest.builder().bucket(bucket).key(key).build()))
					.isInstanceOf(NoSuchKeyException.class);
		} finally {
			s3Client.deleteBucket(DeleteBucketRequest.builder().bucket(bucket).build());
		}
	}

	@Test
	@DisplayName("UserProfileImageService integrates PostgreSQL, Redis cache eviction, and SeaweedFS S3 storage")
	void userProfileImageServiceUploadsDownloadsEvictsRedisCacheAndDeletes() {
		UserAccount user = new UserAccount("storage-" + UUID.randomUUID() + "@merra.local", "encoded-password");
		user.setFirstName("Seaweed");
		user.setLastName("User");
		user.setGender("OTHER");
		user.setIsEnabled(true);
		UserAccount savedUser = userAccountRepository.save(user);

		String principalRedisKey = RedisKeys.getPrincipalKey(savedUser.getUserId());
		redisTemplate.opsForValue().set(principalRedisKey, "cached-principal");

		SecurityContextHolder.getContext().setAuthentication(
				new UsernamePasswordAuthenticationToken(savedUser, null, savedUser.getAuthorities()));

		try {
			// 1. Initial upload creates bucket in SeaweedFS, persists key in Postgres, and evicts Redis cache
			MockMultipartFile firstFile = new MockMultipartFile(
					"file", "avatar1.png", "image/png", SAMPLE_PNG_1);
			UserProfileImageResponse firstUpload = userProfileImageService.upload(firstFile);

			assertThat(firstUpload.profileUrl()).startsWith("users/" + savedUser.getUserId() + "/profile/").endsWith(".png");
			assertThat(redisTemplate.hasKey(principalRedisKey)).isFalse();

			UserAccount afterFirstUpload = userAccountRepository.findById(savedUser.getUserId()).orElseThrow();
			assertThat(afterFirstUpload.getProfileUrl()).isEqualTo(firstUpload.profileUrl());

			UserProfileImageService.ProfileImage downloadedFirst = userProfileImageService.download();
			assertThat(downloadedFirst.content()).isEqualTo(SAMPLE_PNG_1);
			assertThat(downloadedFirst.contentType()).isEqualTo("image/png");

			// 2. Re-upload replaces key in Postgres and deletes previous object from SeaweedFS
			MockMultipartFile secondFile = new MockMultipartFile(
					"file", "avatar2.png", "image/png", SAMPLE_PNG_2);
			UserProfileImageResponse secondUpload = userProfileImageService.upload(secondFile);
			assertThat(secondUpload.profileUrl()).isNotEqualTo(firstUpload.profileUrl());

			assertThatThrownBy(() -> s3Client.getObjectAsBytes(
					GetObjectRequest.builder().bucket(userBucket).key(firstUpload.profileUrl()).build()))
					.isInstanceOf(NoSuchKeyException.class);

			UserProfileImageService.ProfileImage downloadedSecond = userProfileImageService.download();
			assertThat(downloadedSecond.content()).isEqualTo(SAMPLE_PNG_2);

			// 3. Delete clears Postgres column and removes object from SeaweedFS
			userProfileImageService.delete();

			UserAccount afterDelete = userAccountRepository.findById(savedUser.getUserId()).orElseThrow();
			assertThat(afterDelete.getProfileUrl()).isNull();
			assertThatThrownBy(() -> userProfileImageService.download())
					.isInstanceOf(EntityNotFoundException.class);
		} finally {
			userAccountRepository.deleteById(savedUser.getUserId());
			redisTemplate.delete(principalRedisKey);
		}
	}
}
