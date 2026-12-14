package com.dropthepack.shared.persistence;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceContext;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * Row locks ({@code SELECT ... FOR UPDATE}) that work whether or not the entity was already read in
 * this transaction. A plain locking query fails when the persistence context holds an older copy of the
 * row; refreshing the managed instance under the lock always yields the current row.
 * Must be called inside a transaction.
 */
@Component
public class RowLocks {

    @PersistenceContext
    private EntityManager em;

    public <T> Optional<T> lock(Class<T> type, Object id) {
        T entity = em.find(type, id);
        if (entity == null) {
            return Optional.empty();
        }
        em.flush();
        em.refresh(entity, LockModeType.PESSIMISTIC_WRITE);
        return Optional.of(entity);
    }
}
