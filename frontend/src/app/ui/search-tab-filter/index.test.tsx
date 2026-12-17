import { fireEvent, render, screen } from '@testing-library/react';
import { ReactNode } from 'react';
import { beforeEach, describe, expect, test, vi } from 'vitest';

import { getTagsStats } from '@/app/api';
import { SearchParams } from '@/app/types';
import { tagFilters, tagsStats } from '@/test/fixtures';
import SearchTabFilter from './index';

vi.mock('@/app/api', () => ({
    getTagsStats: vi.fn(),
}));

vi.mock('@rescui/chip-list', async () => {
    const { Children, isValidElement } = await import('react');
    const Chip = ({ children }: { children: ReactNode }) => <>{children}</>;
    const ChipList = ({ children, onChange, value }: {
        children: ReactNode;
        onChange: (index: number) => void;
        value: number;
    }) => {
        let chipIndex = -1;
        return (
            <div>
                {Children.map(children, (child) => {
                    if (!isValidElement(child) || child.type !== Chip) return child;
                    chipIndex += 1;
                    const index = chipIndex;
                    return (
                        <button aria-pressed={value === index} onClick={() => onChange(index)}>
                            {child}
                        </button>
                    );
                })}
            </div>
        );
    };
    return { Chip, ChipList };
});

vi.mock('@rescui/button', () => ({
    Button: ({ children, onClick }: { children: ReactNode; onClick?: () => void }) => (
        <button onClick={onClick}>{children}</button>
    ),
}));

vi.mock('@rescui/icons', () => ({
    DownIcon: () => null,
    UpIcon: () => null,
}));

// jsdom's window is narrower than the xl breakpoint, so the collapsed view shows 5 top tags.
const renderTabFilter = async (filters: SearchParams) => {
    const setFilters = vi.fn();
    const updateURLFromState = vi.fn();
    render(
        <SearchTabFilter
            filters={filters}
            setFilters={setFilters}
            updateURLFromState={updateURLFromState}
        />,
    );
    await screen.findByRole('button', { name: 'All' });
    return { setFilters, updateURLFromState };
};

const selectedChips = () =>
    screen.getAllByRole('button', { pressed: true }).map((chip) => chip.textContent);

describe('SearchTabFilter', () => {
    beforeEach(() => {
        vi.mocked(getTagsStats).mockResolvedValue(tagsStats());
    });

    test('marks the selected top tag chip', async () => {
        await renderTabFilter(tagFilters('networking'));

        expect(selectedChips()).toEqual(['networking']);
    });

    test('shows a tag outside the top tags as the last, selected chip', async () => {
        await renderTabFilter(tagFilters('aes'));

        expect(selectedChips()).toEqual(['aes']);
        const chips = screen.getAllByRole('button').filter((chip) => chip.textContent !== 'Show more');
        expect(chips[chips.length - 1]).toHaveTextContent('aes');
    });

    test('keeps showing a top tag hidden behind Show more as the last, selected chip', async () => {
        await renderTabFilter(tagFilters('database'));

        expect(selectedChips()).toEqual(['database']);
    });

    test('keeps all top tags visible next to an outside tag in the expanded view', async () => {
        await renderTabFilter(tagFilters('aes'));

        fireEvent.click(screen.getByRole('button', { name: 'Show more' }));

        expect(screen.getByRole('button', { name: 'database' })).toBeInTheDocument();
        expect(selectedChips()).toEqual(['aes']);
    });

    test('clicking All clears the outside tag and resets paging', async () => {
        const { setFilters, updateURLFromState } = await renderTabFilter({ ...tagFilters('aes'), page: 3 });

        fireEvent.click(screen.getByRole('button', { name: 'All' }));

        const expected = { ...tagFilters('aes'), page: 1, tags: [] };
        expect(setFilters).toHaveBeenCalledWith(expected);
        expect(updateURLFromState).toHaveBeenCalledWith(expected);
    });

    test('clicking a top tag replaces the outside tag', async () => {
        const { setFilters } = await renderTabFilter(tagFilters('aes'));

        fireEvent.click(screen.getByRole('button', { name: 'serialization' }));

        expect(setFilters).toHaveBeenCalledWith({ ...tagFilters('aes'), tags: ['serialization'] });
    });

    test('clicking the outside tag chip keeps it applied', async () => {
        const { setFilters } = await renderTabFilter({ ...tagFilters('aes'), page: 3 });

        fireEvent.click(screen.getByRole('button', { name: 'aes' }));

        expect(setFilters).toHaveBeenCalledWith({ ...tagFilters('aes'), page: 1 });
    });
});
