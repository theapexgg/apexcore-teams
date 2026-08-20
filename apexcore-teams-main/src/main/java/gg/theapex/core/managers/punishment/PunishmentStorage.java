package gg.theapex.core.managers.punishment;

import gg.theapex.core.data.Punishment;

import java.util.Collection;
import java.util.List;
import java.util.Map;

public interface PunishmentStorage {

    Map<String, List<Punishment>> loadAll();

    void saveAll(Map<String, List<Punishment>> cache);

    void upsert(Punishment punishment);

    void delete(Collection<Punishment> punishments);

    boolean isAvailable();
}
