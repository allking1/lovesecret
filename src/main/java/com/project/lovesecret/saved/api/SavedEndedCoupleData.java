package com.project.lovesecret.saved.api;

import com.project.lovesecret.breakup.api.ArchiveCopy;
import com.project.lovesecret.breakup.api.EndedCoupleData;
import com.project.lovesecret.saved.service.SavedEndedCoupleService;
import java.util.List;
import org.springframework.stereotype.Component;

/** Lets the ENDED scenario of {@code breakup} archive and delete this module's data; forwards to the service. */
@Component
class SavedEndedCoupleData implements EndedCoupleData {

    private final SavedEndedCoupleService service;

    SavedEndedCoupleData(SavedEndedCoupleService service) {
        this.service = service;
    }

    @Override
    public List<ArchiveCopy> archiveCopies(long coupleId, long ownerId) {
        return service.archiveCopies(coupleId, ownerId);
    }

    @Override
    public void deleteCoupleData(long coupleId) {
        service.deleteCoupleData(coupleId);
    }
}
