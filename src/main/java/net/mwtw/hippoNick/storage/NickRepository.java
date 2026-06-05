package net.mwtw.hippoNick.storage;

import net.mwtw.hippoNick.domain.NickProfile;

import java.util.Collection;
import java.util.Optional;
import java.util.UUID;

public interface NickRepository extends AutoCloseable {
    Optional<NickProfile> find(UUID uuid);

    Collection<NickProfile> findAll();

    void save(NickProfile profile);

    void delete(UUID uuid);

    @Override
    void close();
}
