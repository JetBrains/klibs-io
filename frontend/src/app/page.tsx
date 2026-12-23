//Index page
import { getCategoriesWithProjects, getProjectsCount, getTrending, isTrendingEnabled } from "@/app/api";
import { HOME_TRENDING_CARDS } from "@/app/ui/trending-view";
import PageContent from "@/app/page-content";
import type { Metadata, ResolvingMetadata } from "next";
import { socialMetadata } from "@/app/helpers";

export async function generateMetadata(_: unknown, parent: ResolvingMetadata): Promise<Metadata> {
    const projectsCount = await getProjectsCount();
    const title = `Kotlin Multiplatform Libraries (KMP) – Explore ${projectsCount}+ | Klibs.io`;
    const description = `AI-powered search for Kotlin Multiplatform libraries (KMP). Discover ${projectsCount}+ tools, frameworks, and community libraries for building cross-platform apps with Kotlin Multiplatform.`;

    return {
        title: { absolute: title },
        description,
        ...await socialMetadata(parent, title, description),
    };
}

export default async function Index() {
    const [categoriesResponse, projectsCount, trendingResponse] = await Promise.all([
        getCategoriesWithProjects(),
        getProjectsCount(),
        // One extra card tells the home block whether to offer See All.
        getTrending(1, HOME_TRENDING_CARDS + 1),
    ]);
    const categoryWithProjects = categoriesResponse?.categories || [];
    const categories = categoryWithProjects.map(c => c.category);

    return (
        <PageContent
            categories={categories}
            categoryWithProjects={categoryWithProjects}
            projectsCount={projectsCount}
            trendingEnabled={isTrendingEnabled()}
            trendingResponse={trendingResponse}
        />
    );
}
