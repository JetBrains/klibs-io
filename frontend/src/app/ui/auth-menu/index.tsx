'use client'

import cn from 'classnames';
import {useState} from 'react';
import {Dropdown} from '@rescui/dropdown';
import {Divider, GroupHeader, Menu, MenuItem} from '@rescui/menu';
import {ExitIcon, PersonIcon} from '@rescui/icons';
import {textCn} from '@rescui/typography';

import {CurrentUser} from '@/app/types';

import styles from './styles.module.css';

interface AuthMenuProps {
    user: CurrentUser;
    isSigningOut: boolean;
    onSignOut: () => void;
    className?: string;
}

export default function AuthMenu({user, isSigningOut, onSignOut, className}: AuthMenuProps) {
    const [isOpen, setIsOpen] = useState(false);
    const [activateFirstItem, setActivateFirstItem] = useState(false);
    const [failedAvatarUrl, setFailedAvatarUrl] = useState<string | null>(null);
    const avatarUrl = user.avatarUrl !== failedAvatarUrl ? user.avatarUrl : null;
    const initials = getInitials(user.displayName || user.email || '');
    return (
        <Dropdown
            theme="dark" placement="bottom-end" minWidth="280px" maxWidth="calc(100vw - 32px)"
            className={styles.menu} isOpen={isOpen} onRequestClose={() => setIsOpen(false)}
            closeOnTab
            trigger={({ref}) => (
                <button ref={ref} type="button" aria-label="Account menu" aria-haspopup="menu" aria-expanded={isOpen}
                    className={cn(styles.trigger, className)}
                    onClick={event => {
                        // Keyboard and assistive activation produce clicks with detail=0.
                        setActivateFirstItem(event.detail === 0);
                        setIsOpen(open => !open);
                    }}>
                    {avatarUrl ?
                        // Avatars come from the provider at runtime; load them directly without an image proxy.
                        // eslint-disable-next-line @next/next/no-img-element
                        <img src={avatarUrl} alt="" className={styles.avatar} referrerPolicy="no-referrer"
                            onError={() => setFailedAvatarUrl(avatarUrl)}/> :
                        initials ? <span className={cn(styles.avatar, styles.fallbackAvatar)} aria-hidden="true">
                            {initials}
                        </span> : <PersonIcon aria-hidden="true"/>}
                </button>
            )}>
            <Menu className={styles.list} role="menu" aria-label="Account menu" theme="dark" size="s"
                enableKeyboardNavigation activateFirstItem={activateFirstItem}>
                <GroupHeader className={styles.profile} text={
                    <span className={cn(textCn('rs-text-3'), styles.details)}>
                        <strong className={styles.name}>{user.displayName || 'Your account'}</strong>
                        {user.email && <span className={styles.email}>{user.email}</span>}
                    </span>
                }/>
                <Divider/>
                <MenuItem className={styles.item} role="menuitem" icon={<ExitIcon/>} onClick={onSignOut} disabled={isSigningOut}
                    aria-disabled={isSigningOut}>
                    {isSigningOut ? 'Logging out…' : 'Log out'}
                </MenuItem>
            </Menu>
        </Dropdown>
    );
}

function getInitials(name: string): string {
    const words = name.split(/[\s._]+/).filter(Boolean);
    const letters = words.length > 1 ? words.slice(0, 2).map(word => Array.from(word)[0]) :
        Array.from(words[0] || '').slice(0, 2);
    return letters.join('').toUpperCase();
}
