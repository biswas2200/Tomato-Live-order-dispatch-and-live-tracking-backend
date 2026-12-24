package com.tomatolive.backend.handover.internal;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

interface DeliveryOtpRepository extends JpaRepository<DeliveryOtp, UUID> {

	@Modifying
	@Query(value = """
			INSERT INTO delivery_otps (order_id, otp_hash, issued_at, expires_at)
			VALUES (:orderId, :hash, now(), now() + make_interval(secs => :validSeconds))
			""", nativeQuery = true)
	void issue(UUID orderId, String hash, double validSeconds);

	/** Replaces the code and resets the tries. Returns 0 when no resend is left or the code was used. */
	@Modifying(clearAutomatically = true)
	@Query(value = """
			UPDATE delivery_otps SET otp_hash = :hash, issued_at = now(),
			    expires_at = now() + make_interval(secs => :validSeconds), attempts = 0, resend_count = resend_count + 1
			WHERE order_id = :orderId AND resend_count < 3 AND used_at IS NULL
			""", nativeQuery = true)
	int replace(UUID orderId, String hash, double validSeconds);

	/** Uses up one try before the code is compared, so parallel guesses cannot get extra ones. */
	@Modifying(clearAutomatically = true)
	@Query(value = """
			UPDATE delivery_otps SET attempts = attempts + 1
			WHERE order_id = :orderId AND attempts < 3 AND used_at IS NULL AND expires_at > now()
			""", nativeQuery = true)
	int useOneTry(UUID orderId);

	@Modifying(clearAutomatically = true)
	@Query(value = "UPDATE delivery_otps SET used_at = now() WHERE order_id = :orderId", nativeQuery = true)
	void markUsed(UUID orderId);

}
