package com.cdms.core.change.query;

import java.util.List;

import com.cdms.core.change.domain.ProductChange;
import com.cdms.core.change.domain.ProductSnapshot;

public interface ProductQueryRepository {

    List<ProductSnapshot> findSnapshots(
            PageQuery query
    );

    List<ProductChange> findChanges(
            ChangeHistoryQuery query
    );
}