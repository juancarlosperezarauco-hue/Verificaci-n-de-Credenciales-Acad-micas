package bo.edu.uagrm.credenciales.sharing;

import jakarta.persistence.*;

import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

/** Immutable selection. Composite ownership foreign keys are enforced by Flyway. */
@Entity
@Table(
        name = "credential_share_items",
        uniqueConstraints = @UniqueConstraint(columnNames = {"share_id", "position"}))
@IdClass(CredentialShareItem.Key.class)
class CredentialShareItem {
    @Id
    @Column(name = "share_id")
    UUID shareId;

    @Id
    @Column(name = "credential_id")
    UUID credentialId;

    @Column(name = "student_id", nullable = false)
    UUID studentId;

    @Column(nullable = false)
    int position;

    public static class Key implements Serializable {
        public UUID shareId, credentialId;

        public Key() {}

        @Override
        public boolean equals(Object other) {
            return other instanceof Key k
                    && Objects.equals(shareId, k.shareId)
                    && Objects.equals(credentialId, k.credentialId);
        }

        @Override
        public int hashCode() {
            return Objects.hash(shareId, credentialId);
        }
    }
}
