package com.tomatolive.backend.accounts;

import com.tomatolive.backend.shared.CurrentUser;

/** Creates signed login tokens. */
public interface TokenIssuer {

	/** Signs a token that carries the person's id, role and outlet. */
	String issue(CurrentUser user);

}
