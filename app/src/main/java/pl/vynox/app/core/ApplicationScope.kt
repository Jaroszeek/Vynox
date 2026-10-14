package pl.vynox.app.core

import javax.inject.Qualifier

/** Zasięg korutyn żyjący tyle co proces: prace, które nie mogą przepaść razem z ekranem (np. zapis ustawień). */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ApplicationScope
