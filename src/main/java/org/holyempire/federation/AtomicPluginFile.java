/*
 * Copyright (c) 2026, Holy Empire
 * All rights reserved.
 *
 * Licensed under the BSD 2-Clause License. See LICENSE.
 */

package org.holyempire.federation;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import net.runelite.client.util.Filepath;

/** Atomic replacement within RuneLite's plugin storage; callers validate content and paths. */
final class AtomicPluginFile
{
	private AtomicPluginFile()
	{
	}

	static void write(Filepath directory, Filepath target, byte[] bytes, String prefix, boolean durable)
		throws IOException
	{
		Filepath temporary = directory.createTempFile(prefix, ".tmp");
		try
		{
			if (durable)
			{
				// Preserve the owner-only mode of the temporary file and flush critical data.
				try (FileChannel channel = temporary.openFileChannel(
					StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING))
				{
					ByteBuffer buffer = ByteBuffer.wrap(bytes);
					while (buffer.hasRemaining())
					{
						channel.write(buffer);
					}
					channel.force(true);
				}
			}
			else
			{
				temporary.write(bytes, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING);
			}
			try
			{
				temporary.moveTo(target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
			}
			catch (AtomicMoveNotSupportedException unsupported)
			{
				temporary.moveTo(target, StandardCopyOption.REPLACE_EXISTING);
			}
		}
		finally
		{
			temporary.deleteIfExists();
		}
	}
}
