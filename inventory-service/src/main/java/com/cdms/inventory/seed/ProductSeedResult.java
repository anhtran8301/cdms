package com.cdms.inventory.seed;

public record ProductSeedResult(

        String dataset,

        long seed,

        int requested,

        int created,

        long durationMs

) {
}