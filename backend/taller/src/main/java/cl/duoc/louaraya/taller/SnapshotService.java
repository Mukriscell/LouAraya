package cl.duoc.louaraya.taller;

import cl.duoc.louaraya.common.Profile;
import cl.duoc.louaraya.common.FairEvent;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Set;

import static cl.duoc.louaraya.taller.TallerModels.Snapshot;

@Service
class SnapshotService {
    private final CatalogService catalog;
    private final RequestService requests;
    private final MemberData members;

    SnapshotService(CatalogService catalog, RequestService requests, MemberData members) {
        this.catalog = catalog;
        this.requests = requests;
        this.members = members;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Snapshot read(Profile actor, List<FairEvent> events) {
        boolean commercialAccess = actor.canAccessRequests();
        return new Snapshot(actor, catalog.products(actor),
                commercialAccess ? requests.list(actor) : List.of(), members.favorites(actor, "PRODUCT"),
                catalog.collections(actor), commercialAccess ? catalog.campaigns(actor) : List.of(),
                events == null ? List.of() : events,
                members.notices(actor), members.favorites(actor, "COLLECTION"), List.of(), List.of(),
                actor.canManageStock() ? requests.movements(actor) : List.of(),
                commercialAccess ? members.hiddenRequests(actor) : Set.of(), events == null);
    }
}
