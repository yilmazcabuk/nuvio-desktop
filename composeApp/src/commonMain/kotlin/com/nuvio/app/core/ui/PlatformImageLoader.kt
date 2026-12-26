package com.nuvio.app.core.ui

import coil3.ComponentRegistry
import coil3.ImageLoader

internal expect fun ImageLoader.Builder.configurePlatformImageLoader(): ImageLoader.Builder

internal expect fun ComponentRegistry.Builder.addPlatformDecoders()
