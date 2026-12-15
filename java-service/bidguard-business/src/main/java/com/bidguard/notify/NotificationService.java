package com.bidguard.notify;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.bidguard.common.PageResp;
import com.bidguard.notify.dto.NotificationResp;
import com.bidguard.notify.entity.Notification;
import com.bidguard.notify.mapper.NotificationMapper;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Objects;

@Service
public class NotificationService {
    private final NotificationMapper notificationMapper;

    public NotificationService(NotificationMapper notificationMapper) {
        this.notificationMapper = notificationMapper;
    }

    public void create(Long userId, String title, String content, int type, Long bizId) {
        if (userId == null) {
            return;
        }
        Notification notification = new Notification();
        notification.setUserId(userId);
        notification.setTitle(title);
        notification.setContent(content);
        notification.setType(type);
        notification.setBizId(bizId);
        notification.setReadFlag(0);
        notificationMapper.insert(notification);
    }

    public PageResp<NotificationResp> list(Long userId, long page, long size, Integer readFlag) {
        long safePage = Math.max(page, 1);
        long safeSize = Math.min(Math.max(size, 1), 100);
        Page<Notification> p = notificationMapper.selectPage(new Page<>(safePage, safeSize),
            new LambdaQueryWrapper<Notification>()
                .eq(Notification::getUserId, userId)
                .eq(readFlag != null, Notification::getReadFlag, readFlag)
                .orderByDesc(Notification::getId));
        List<NotificationResp> records = p.getRecords().stream()
            .map(n -> new NotificationResp(n.getId(), n.getTitle(), n.getContent(), n.getType(),
                n.getBizId(), n.getReadFlag(), n.getCreatedAt()))
            .toList();
        return new PageResp<>(p.getTotal(), safePage, safeSize, records);
    }

    public long unreadCount(Long userId) {
        return Objects.requireNonNullElse(notificationMapper.selectCount(new LambdaQueryWrapper<Notification>()
            .eq(Notification::getUserId, userId)
            .eq(Notification::getReadFlag, 0)), 0L);
    }

    public void markRead(Long userId, Long id) {
        notificationMapper.update(null, new LambdaUpdateWrapper<Notification>()
            .eq(Notification::getId, id)
            .eq(Notification::getUserId, userId)
            .set(Notification::getReadFlag, 1));
    }

    public int markAllRead(Long userId) {
        return notificationMapper.update(null, new LambdaUpdateWrapper<Notification>()
            .eq(Notification::getUserId, userId)
            .eq(Notification::getReadFlag, 0)
            .set(Notification::getReadFlag, 1));
    }
}
