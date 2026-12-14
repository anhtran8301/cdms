package com.cdms.core.change.query;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.cdms.core.change.domain.ProductChange;
import com.cdms.core.change.domain.ProductSnapshot;
import com.cdms.core.change.persistence.ProductSnapshotRepository;

@Service
@Transactional(readOnly = true)
public class ProductQueryService {

    private final ProductQueryRepository queryRepository;

    private final ProductSnapshotRepository snapshotRepository;

    public ProductQueryService(
            ProductQueryRepository queryRepository,
            ProductSnapshotRepository snapshotRepository
    ) {

        this.queryRepository = queryRepository;
        this.snapshotRepository = snapshotRepository;
    }

    public ProductSnapshot getSnapshot(int productId) {

        validateProductId(productId);

        return snapshotRepository.findById(productId)
                .orElseThrow(() ->
                        new ProductSnapshotNotFoundException(
                                productId
                        )
                );
    }

    public PageResponse<ProductSnapshot> getSnapshots(
            PageQuery query
    ) {

        return PageResponse.from(
                queryRepository.findSnapshots(query),
                query
        );
    }

    public PageResponse<ProductChange> getChanges(
            ChangeHistoryQuery query
    ) {

        return PageResponse.from(
                queryRepository.findChanges(query),
                query.page()
        );
    }

    public PageResponse<ProductChange> getProductChanges(
            ChangeHistoryQuery query
    ) {

        if (query.productId() == null) {

            throw new IllegalArgumentException(
                    "Product ID is required"
            );
        }

        getSnapshot(query.productId());

        return getChanges(query);
    }

    private void validateProductId(int productId) {

        if (productId <= 0) {

            throw new IllegalArgumentException(
                    "Product ID must be positive"
            );
        }
    }
}