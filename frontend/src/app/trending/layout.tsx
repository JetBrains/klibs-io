import type { Metadata, ResolvingMetadata } from "next";
import React from "react";
import { socialMetadata } from "@/app/helpers";
import { TRENDING_WINDOW_DAYS } from "@/app/constants";

export async function generateMetadata(_: unknown, parent: ResolvingMetadata): Promise<Metadata> {
    const title = "Trending Kotlin Multiplatform Libraries | Klibs.io";
    const description = "Kotlin Multiplatform libraries gaining GitHub stars faster than their usual pace "
        + `over the last ${TRENDING_WINDOW_DAYS} days.`;

    return {
        title: { absolute: title },
        description,
        ...await socialMetadata(parent, title, description),
    };
}

export default function TrendingLayout({ children }: { children: React.ReactNode }) {
    return <>{children}</>;
}
