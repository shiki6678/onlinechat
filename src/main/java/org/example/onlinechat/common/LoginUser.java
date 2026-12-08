package org.example.onlinechat.common;
import org.springframework.stereotype.Service;

import java.io.Serial;
import java.io.Serializable;





    public record LoginUser(Integer userId) implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
    }

