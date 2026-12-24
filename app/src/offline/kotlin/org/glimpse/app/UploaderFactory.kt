package org.glimpse.app

import org.glimpse.feature.search.NoOpReverseImageUploader
import org.glimpse.feature.search.ReverseImageUploader

fun createReverseImageUploader(): ReverseImageUploader = NoOpReverseImageUploader
