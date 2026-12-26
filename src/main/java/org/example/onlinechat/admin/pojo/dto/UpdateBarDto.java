package org.example.onlinechat.admin.pojo.dto;

import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;
import org.example.onlinechat.bar.pojo.dto.CreateBarDto;

@Getter
@Setter
public class UpdateBarDto extends CreateBarDto {
    @Size(max = 500)
    private String reason;
}
