package com.example.medtrack.di

import javax.inject.Qualifier

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ApplicationCoroutineScope

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class LocalPatientSource

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class PatientDeviceIdentifier