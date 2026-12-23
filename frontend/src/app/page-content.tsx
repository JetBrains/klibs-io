"use client"

import React, {Suspense, useState, useEffect} from "react";
import {
    Category,
    CategoryWithProjects,
    TrendingResponse,
    parseTargetGroupFilters, SearchMode,
    SearchParams,
    SearchSort
} from "@/app/types";
import {useSearchParams, useRouter} from "next/navigation";
import { toCategorySlug } from "@/app/helpers";

import SearchContainer from "@/app/ui/search-container";
import {SearchResults} from "@/app/ui/search-results/search-results";
import CategoriesView from "@/app/ui/categories-view";
import TrendingView from "@/app/ui/trending-view";
import CategoryResults from "@/app/ui/category-results";
import Container from "@/app/ui/container";

import FocusManager from '@rescui/focus-manager';
import {useDebouncedCallback} from "@/app/hooks/use-debounced-callback";
import {HOME_RESET_EVENT} from "@/app/constants";

interface PageContentProps {
    categories: Category[];
    categoryWithProjects: CategoryWithProjects[];
    projectsCount: string;
    trendingEnabled?: boolean;
    /** Null when the request failed; the block then says the data is unavailable. */
    trendingResponse?: TrendingResponse | null;
}

function hasActiveFilters(filters: SearchParams): boolean {
    return !!(
        filters.query ||
        (filters.platforms && filters.platforms.length > 0) ||
        (filters.tags && filters.tags.length > 0) ||
        filters.mode === 'packages'
    );
}

function FilterWithResults(
    { categories, categoryWithProjects, projectsCount, trendingEnabled = false, trendingResponse = null }: PageContentProps
) {
    const searchParams = useSearchParams();
    const router = useRouter();
    const [filters, setFilters] = useState<SearchParams>(
        () => getSearchParamsFromUrl(searchParams)
    );

    const categorySlug = searchParams.get("category");
    const selectedCategory = categorySlug
        ? categories.find(c => toCategorySlug(c.name) === categorySlug)
        : null;

    // Category search state (separate from main search) - initialize from URL.
    // categorySearchQuery is the live input text; appliedCategoryQuery is its
    // debounced version that drives fetching and the URL
    const [categorySearchQuery, setCategorySearchQuery] = useState<string>(
        () => selectedCategory ? (searchParams.get("query") || "") : ""
    );
    const [appliedCategoryQuery, setAppliedCategoryQuery] = useState<string>(categorySearchQuery);

    // Redirect to home if category slug is invalid. This is up to discussion how to handle this scenario
    useEffect(() => {
        if (categorySlug && !selectedCategory) {
            router.replace('/');
        }
    }, [categorySlug, selectedCategory, router]);

    // Logo click on the index page: drop filters and remount the search field to clear its input
    const [resetKey, setResetKey] = useState(0);
    useEffect(() => {
        const onReset = () => {
            setFilters({page: 1});
            setResetKey(k => k + 1);
        };
        window.addEventListener(HOME_RESET_EVENT, onReset);
        return () => window.removeEventListener(HOME_RESET_EVENT, onReset);
    }, []);

    const showCategoriesView = !hasActiveFilters(filters) && !categorySlug;

    const updateURLFromState = (state: SearchParams, options?: { scroll?: boolean }) => {
        const newSearchParams = new URLSearchParams();
        if (state.mode === 'packages') newSearchParams.set('mode', state.mode);
        if (state.query) newSearchParams.set('query', state.query);
        if (state.platforms && state.platforms.length > 0) {
            state.platforms.forEach((platform) => newSearchParams.append('platforms', platform));
        }
        if (state.sort) newSearchParams.set('sort', state.sort);
        if (state.page && state.page > 1) newSearchParams.set('page', state.page.toString());
        if (state.limit) newSearchParams.set('limit', state.limit.toString());
        if (state.tags && state.tags.length > 0) {
            state.tags.forEach((tag) => newSearchParams.append('tags', tag));
        }
        // Typing passes scroll: false — scroll-to-top would unmount the
        // compact sticky filter and steal focus from its input mid-typing.
        // Sort/tag/platform/mode changes keep the default scroll-to-top.
        router.push(`/?${newSearchParams.toString()}`, { scroll: options?.scroll ?? true });
    };

    const updateCategoryURL = (query: string) => {
        const newSearchParams = new URLSearchParams();
        newSearchParams.set('category', categorySlug!);
        if (query) {
            newSearchParams.set('query', query);
        }
        router.push(`/?${newSearchParams.toString()}`, { scroll: false });
    };

    const applyCategorySearchNow = (query: string) => {
        setAppliedCategoryQuery(query);
        updateCategoryURL(query);
    };

    const applyCategorySearch = useDebouncedCallback(applyCategorySearchNow, 200);

    const handleCategoryReset = () => {
        applyCategorySearch.cancel();
        setCategorySearchQuery("");
        setAppliedCategoryQuery("");
        router.push('/');
    };

    const handleCategorySearch = (query: string) => {
        setCategorySearchQuery(query);
        applyCategorySearch(query);
    };

    const handleCategorySearchEnter = (query: string) => {
        applyCategorySearch.cancel();
        setCategorySearchQuery(query);
        applyCategorySearchNow(query);
    };

    const handleCategorySearchClear = () => {
        applyCategorySearch.cancel();
        setCategorySearchQuery("");
        setAppliedCategoryQuery("");
        updateCategoryURL("");
    };

    // Reset category search query when leaving category view
    useEffect(() => {
        if (!selectedCategory) {
            applyCategorySearch.cancel();
            setCategorySearchQuery("");
            setAppliedCategoryQuery("");
        }
    }, [selectedCategory, applyCategorySearch]);

    return (
        <>
            <SearchContainer
                key={resetKey}
                filters={filters}
                setFilters={setFilters}
                updateURLFromState={updateURLFromState}
                hideTagsFilter={!!selectedCategory}
                selectedCategory={selectedCategory?.name}
                onCategoryReset={handleCategoryReset}
                categorySearchQuery={categorySearchQuery}
                onCategorySearch={handleCategorySearch}
                onCategorySearchEnter={handleCategorySearchEnter}
                onCategorySearchClear={handleCategorySearchClear}
                projectsCount={projectsCount}
            />

            <Container mode={"container"} className="padding-top-small padding-bottom-large">
                {selectedCategory ? (
                    <CategoryResults category={selectedCategory} searchQuery={appliedCategoryQuery} />
                ) : showCategoriesView ? (
                    <CategoriesView
                        categoryWithProjects={categoryWithProjects}
                        trending={trendingEnabled ? <TrendingView response={trendingResponse} /> : undefined}
                    />
                ) : (
                    <SearchResults
                        filters={filters}
                        setFilters={setFilters}
                        updateURLFromState={updateURLFromState}
                        isPackageSearch={filters.mode === 'packages'}
                    />
                )}
            </Container>
        </>
    );
}

export default function PageContent(
    { categories, categoryWithProjects, projectsCount, trendingEnabled, trendingResponse }: PageContentProps
) {

    useEffect(() => {
        const focusManager = new FocusManager();
        return () => {
            focusManager.destroy();
        };
    }, []);

    return (
        <Suspense>
            <FilterWithResults
                categories={categories}
                categoryWithProjects={categoryWithProjects}
                projectsCount={projectsCount}
                trendingEnabled={trendingEnabled}
                trendingResponse={trendingResponse}
            />
        </Suspense>
    );
}

function getSearchParamsFromUrl(
    searchParams: URLSearchParams
): SearchParams {
    const params: SearchParams = {
        page: 1,
    };

    const query = searchParams.get("query") || "";
    const platforms = parseTargetGroupFilters(searchParams.getAll("platforms"));
    const sort = searchParams.get("sort") || "";
    const tags = searchParams.getAll("tags") || [];
    const mode = searchParams.get("mode") || "";

    if (query) {
        params.query = query;
    }
    if (platforms.length > 0) {
        params.platforms = platforms;
    }
    if (sort) {
        params.sort = sort as SearchSort;
    }
    if (tags.length > 0) {
        params.tags = tags;
    }

    if (mode) {
        params.mode = mode as SearchMode;
    }

    return params;
}
