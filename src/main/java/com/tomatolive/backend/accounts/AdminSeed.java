package com.tomatolive.backend.accounts;

/** Creates the first operations account. */
public interface AdminSeed {

	/** Creates the admin unless that email exists. Does nothing when either value is blank. */
	void createIfMissing(String email, String password);

}
