package com.asgerjon.comp1337

import com.intellij.credentialStore.CredentialAttributes
import com.intellij.credentialStore.generateServiceName
import com.intellij.ide.passwordSafe.PasswordSafe

/**
 * IDE glue: keeps the external server's token in the IDE's password
 * storage (the system keychain by default), never in the settings
 * files. Blocking; must not be called on the UI thread.
 */
object PasswordSafeTokenStore : TokenStore {
  private val attributes = CredentialAttributes(
    generateServiceName("comp1337", "external server API token")
  )

  override fun load(): String? =
    PasswordSafe.instance.getPassword(attributes)

  override fun save(token: String?) {
    PasswordSafe.instance.setPassword(attributes, token)
  }
}
