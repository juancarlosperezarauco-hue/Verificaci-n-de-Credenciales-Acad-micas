package bo.edu.uagrm.credenciales.sharing;

import bo.edu.uagrm.credenciales.credential.*;

import jakarta.persistence.EntityManager;
import jakarta.persistence.criteria.Predicate;

import org.springframework.stereotype.Repository;

import java.util.*;

/** All filters are bound and always include the global student owner. */
@Repository
class SharedCredentialQuery {
    private final EntityManager em;

    SharedCredentialQuery(EntityManager em) {
        this.em = em;
    }

    List<Credential> candidates(UUID student, UUID institution, Integer year, String type) {
        var filter = new CredentialFilters(year, type, null);
        var cb = em.getCriteriaBuilder();
        var query = cb.createQuery(Credential.class);
        var root = query.from(Credential.class);
        root.fetch("tenant");
        var conditions = new ArrayList<Predicate>();
        conditions.add(cb.equal(root.get("studentAccount").get("id"), student));
        conditions.add(cb.notEqual(root.get("status"), CredentialStatus.DRAFT));
        if (institution != null)
            conditions.add(cb.equal(root.get("tenant").get("id"), institution));
        if (filter.type() != null)
            conditions.add(cb.equal(root.get("credentialType"), filter.type()));
        if (year != null) {
            conditions.add(cb.greaterThanOrEqualTo(root.get("issuedAt"), filter.start()));
            conditions.add(cb.lessThan(root.get("issuedAt"), filter.end()));
        }
        query.select(root)
                .where(conditions.toArray(Predicate[]::new))
                .orderBy(cb.desc(root.get("issuedAt")), cb.desc(root.get("id")));
        return em.createQuery(query)
                .setMaxResults(CredentialSharingService.MAX_ITEMS + 1)
                .getResultList();
    }

    List<Credential> selected(UUID student, Collection<UUID> ids) {
        if (ids.isEmpty()) return List.of();
        return em.createQuery(
                        "select c from Credential c join fetch c.tenant where c.studentAccount.id=:student and c.id in :ids and c.status<>:draft",
                        Credential.class)
                .setParameter("student", student)
                .setParameter("ids", ids)
                .setParameter("draft", CredentialStatus.DRAFT)
                .getResultList();
    }
}
