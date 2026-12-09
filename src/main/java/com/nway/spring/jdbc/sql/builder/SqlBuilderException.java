package com.nway.spring.jdbc.sql.builder;

import com.nway.spring.jdbc.NwayJdbcException;

public class SqlBuilderException extends NwayJdbcException {

	private static final long serialVersionUID = -5134089331808637580L;

	public SqlBuilderException() {
		super();
	}

	public SqlBuilderException(Throwable cause) {
		super(cause);
	}
	
	public SqlBuilderException(String message) {
		super(message);
	}

	public SqlBuilderException(String message, Throwable cause) {
		super(message, cause);
	}
	
}
