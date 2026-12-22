'use client'

import {useState} from 'react';
import cn from 'classnames';
import {ThumbsUpIcon, ThumbsUpOutlineIcon} from '@rescui/icons';
import {textCn} from '@rescui/typography';

import {AUTH_ENABLED} from '@/app/constants';
import type {ProjectLikeState} from '@/app/types';
import {useAuthenticationContext} from '@/app/ui/auth-provider';
import {useProjectLikes} from '@/app/ui/project-likes-provider';

import styles from './styles.module.css';

interface LikeButtonProps {
    projectId: number;
    likesCount: number;
}

function EnabledLikeButton({projectId, likesCount}: LikeButtonProps) {
    const auth = useAuthenticationContext();
    const likes = useProjectLikes();
    const [pendingLikeState, setPendingLikeState] = useState<ProjectLikeState>();

    const project = pendingLikeState ?? likes.getProjectState(projectId, likesCount);
    const LikeIcon = project.likedByMe ? ThumbsUpIcon : ThumbsUpOutlineIcon;

    async function onClick() {
        auth.closeNotification();
        if (auth.status === 'ready' && auth.user) {
            setPendingLikeState({
                projectId,
                likedByMe: !project.likedByMe,
                likesCount: project.likesCount + (project.likedByMe ? -1 : 1),
            });
        }
        await likes.changeLike(projectId, !project.likedByMe);
        setPendingLikeState(undefined);
    }

    return <button type="button" className={cn(textCn('rs-text-3'), styles.button, {[styles.liked]: project.likedByMe})}
        aria-label={project.likedByMe ? 'Unlike project' : 'Like project'} aria-pressed={project.likedByMe}
        disabled={likes.status !== 'ready' || likes.savingProjectIds.has(projectId)}
        onClick={onClick}>
        <LikeIcon size="s"/>
        <span>{project.likesCount.toLocaleString('en-US')}</span>
    </button>;
}

export default function LikeButton(props: LikeButtonProps) {
    return AUTH_ENABLED ? <EnabledLikeButton {...props}/> : null;
}
