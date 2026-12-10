package com.nway.spring.jdbc.performance.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.nway.spring.jdbc.annotation.enums.ColumnType;

@com.nway.spring.jdbc.annotation.Table("t_computer_software")
@TableName("t_computer_software")
public class ComputerSoftware {

	private int softwareId;

	@com.nway.spring.jdbc.annotation.Column(name = "computer_id", type = ColumnType.ID)
	private int computerId;

	public int getSoftwareId() {
		return softwareId;
	}

	public void setSoftwareId(int softwareId) {
		this.softwareId = softwareId;
	}

	public int getComputerId() {
		return computerId;
	}

	public void setComputerId(int computerId) {
		this.computerId = computerId;
	}

}
