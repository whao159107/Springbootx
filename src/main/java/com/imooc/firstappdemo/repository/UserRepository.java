package com.imooc.firstappdemo.repository;

import com.imooc.firstappdemo.domain.User;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * {@link User} 对象仓库
 */
@Repository
public class UserRepository {

    /**
     * 采用内存型的存储方式 - Map
     */
    private final ConcurrentMap<Integer, User> repository = new ConcurrentHashMap<>();

    private final AtomicInteger idGenerator = new AtomicInteger();

    /**
     * 保存用户对象
     *
     * @param user {@link User} 对象
     * @return 如果保存成功，返回 <code>true</code>，否则，返回 <code>false</code>
     */
    public boolean save(User user) {
        // ID 从 1 开始
        Integer id = idGenerator.incrementAndGet();
        // 设置 ID
        user.setId(id);
        return repository.put(id, user) == null;
    }

    /**
     * 查询所有的用户对象
     *
     * @return 所有用户对象的集合（{@link ConcurrentHashMap} 的弱一致视图）
     */
    public Collection<User> findAll() {
        return repository.values();
    }
}
