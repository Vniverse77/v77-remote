package dev.ccpocket.app.memo

private object NoOpMemoFiles : MemoFiles {
    override fun read(dir: String, name: String): MemoRead<ByteArray> = MemoRead.Missing
    override fun write(dir: String, name: String, bytes: ByteArray): MemoWrite<Unit> = MemoWrite.NotWritten()
    override fun delete(dir: String, name: String): MemoWrite<Unit> = MemoWrite.Durable(Unit)
    override fun listDirs(dir: String): List<String> = emptyList()
    override fun listFiles(dir: String): List<String> = emptyList()
    override fun deleteDir(dir: String): MemoWrite<Unit> = MemoWrite.Durable(Unit)
}

actual fun platformMemoFiles(): MemoFiles = NoOpMemoFiles
