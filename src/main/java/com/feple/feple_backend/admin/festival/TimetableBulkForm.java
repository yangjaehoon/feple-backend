package com.feple.feple_backend.admin.festival;

import com.feple.feple_backend.timetable.service.TimetableBulkService;
import lombok.Getter;
import lombok.Setter;

/** 타임테이블 "한 번에 입력" 폼. 체크박스는 해제하면 값이 오지 않으므로 기본값이 false다. */
@Getter
@Setter
public class TimetableBulkForm {

    private String timetableText = "";
    private String sourceUrl;
    private boolean createMissingStages;
    private boolean saveUnregisteredAsCandidates;

    TimetableBulkService.BulkInput toInput() {
        return new TimetableBulkService.BulkInput(timetableText, sourceUrl, createMissingStages,
                saveUnregisteredAsCandidates);
    }
}
