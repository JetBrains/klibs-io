import { fireEvent, render, screen } from '@testing-library/react';
import { describe, expect, test, vi } from 'vitest';

import { trackEvent } from '@/app/analytics';
import Tags from './index';

vi.mock('@/app/analytics', () => ({
    GAEvent: { PROJECT_TAG_CLICK: 'project-tag-click' },
    trackEvent: vi.fn(),
}));

describe('Tags', () => {
    test('links each tag to the search by that tag', () => {
        render(<Tags tags={['compose-ui', 'compose']} projectName="compose-multiplatform" />);

        expect(screen.getByRole('link', { name: '#compose-ui' })).toHaveAttribute('href', '/?tags=compose-ui');
        expect(screen.getByRole('link', { name: '#compose' })).toHaveAttribute('href', '/?tags=compose');
    });

    test('encodes special characters in the tag search link', () => {
        render(<Tags tags={['c++ & co']} projectName="compose-multiplatform" />);

        expect(screen.getByRole('link', { name: '#c++ & co' })).toHaveAttribute('href', '/?tags=c%2B%2B+%26+co');
    });

    test('tracks the clicked tag with the project name', () => {
        render(<Tags tags={['compose']} projectName="compose-multiplatform" />);

        fireEvent.click(screen.getByRole('link', { name: '#compose' }));

        expect(trackEvent).toHaveBeenCalledWith('project-tag-click', {
            eventCategory: 'compose-multiplatform',
            eventLabel: 'compose',
        });
    });
});
