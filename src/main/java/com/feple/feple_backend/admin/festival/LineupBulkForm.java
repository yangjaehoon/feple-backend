package com.feple.feple_backend.admin.festival;

import com.feple.feple_backend.artistfestival.service.LineupBulkService;
import lombok.Getter;
import lombok.Setter;

/** 라인업 "한 번에 입력" 폼. 체크박스는 해제하면 값이 오지 않으므로 기본값이 false다. */
@Getter
@Setter
public class LineupBulkForm {

    private String lineupText = "";
    private String sourceUrl;
    private boolean saveUnregisteredAsCandidates;

    LineupBulkService.BulkInput toInput() {
        return new LineupBulkService.BulkInput(lineupText, sourceUrl, saveUnregisteredAsCandidates);
    }
}
