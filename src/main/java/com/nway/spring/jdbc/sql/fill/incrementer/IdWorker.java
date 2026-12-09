/*
 * Copyright (c) 2011-2020, baomidou (jobob@qq.com).
 * <p>
 * Licensed under the Apache License, Version 2.0 (the "License"); you may not
 * use this file except in compliance with the License. You may obtain a copy of
 * the License at
 * <p>
 * https://www.apache.org/licenses/LICENSE-2.0
 * <p>
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS, WITHOUT
 * WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied. See the
 * License for the specific language governing permissions and limitations under
 * the License.
 */
package com.nway.spring.jdbc.sql.fill.incrementer;

import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 高效GUID产生算法(sequence),基于Snowflake实现64位自增ID算法。
 * <p>
 * 优化开源项目 https://gitee.com/yu120/sequence
 * </p>
 * <p>
 * 修改：删除了不必要的方法
 * <p>
 * 多实例部署时，需通过系统属性或环境变量显式指定唯一的 workerId 与 datacenterId：
 * <ul>
 *   <li>系统属性：-Dnway.workerId=1 -Dnway.datacenterId=1</li>
 *   <li>环境变量：NWAY_WORKER_ID=1、NWAY_DATACENTER_ID=1</li>
 * </ul>
 * 未配置时按 MAC + PID 自动推导，容器环境下 PID 可能相同，仍存在碰撞风险。
 * 多实例之间不保证 ID 全局单调递增，只保证同一实例内递增与全局唯一（workerId 唯一时）。
 *
 * @author hubin
 * @modifier zdtjss@163.com
 * @since 2016-08-01
 */
public class IdWorker {

    private static final Log log = LogFactory.getLog(IdWorker.class);

    /**
     * 毫秒格式化时间
     */
    public static final DateTimeFormatter MILLISECOND = DateTimeFormatter.ofPattern("yyyyMMddHHmmssSSS");

    private static final Sequence SEQUENCE = createSequence();

    private static Sequence createSequence() {
        Long workerId = getLongConfig("nway.workerId", "NWAY_WORKER_ID");
        Long datacenterId = getLongConfig("nway.datacenterId", "NWAY_DATACENTER_ID");
        if (workerId != null && datacenterId != null) {
            try {
                return new Sequence(workerId, datacenterId);
            } catch (IllegalArgumentException e) {
                log.warn("非法的 nway.workerId/nway.datacenterId 配置，将使用自动推导值：" + e.getMessage());
            }
        } else if (workerId != null || datacenterId != null) {
            log.warn("nway.workerId 与 nway.datacenterId 需要同时配置才生效，将使用自动推导值");
        }
        return new Sequence();
    }

    private static Long getLongConfig(String propertyName, String envName) {
        String value = System.getProperty(propertyName);
        if (value == null || value.trim().isEmpty()) {
            value = System.getenv(envName);
        }
        if (value == null || value.trim().isEmpty()) {
            return null;
        }
        try {
            return Long.valueOf(value.trim());
        } catch (NumberFormatException e) {
            log.warn("非法的 " + propertyName + " 配置：" + value);
            return null;
        }
    }

    /**
     * 获取唯一ID
     *
     * @return id
     */
    public static long getId() {
        return SEQUENCE.nextId();
    }

    /**
     * 获取唯一ID
     *
     * @return id
     */
    public static String getIdStr() {
        return String.valueOf(SEQUENCE.nextId());
    }

    /**
     * 格式化的毫秒时间
     */
    public static String getMillisecond() {
        return LocalDateTime.now().format(MILLISECOND);
    }

    /**
     * 时间 ID = Time + ID
     * <p>例如：可用于商品订单 ID</p>
     */
    public static String getTimeId() {
        return getMillisecond() + getIdStr();
    }

    /**
     * 使用ThreadLocalRandom获取UUID获取更优的效果 去掉"-"
     */
    public static String get32UUID() {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        return new UUID(random.nextLong(), random.nextLong()).toString().replace("-", "");
    }

}
