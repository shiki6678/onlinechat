package org.example.onlinechat.common;
import org.springframework.stereotype.Service;

import java.io.Serial;
import java.io.Serializable;





    public record LoginUser(Integer userId,Integer role) implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        public LoginUser(Integer userId) {
            this(userId, 0);
        }
    }

