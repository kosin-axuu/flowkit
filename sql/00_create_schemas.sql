-- flowkit 建库：引擎两库 + admin + 业务案例 + 公共人事 OA（见 ADR-0005/0006/0011）
CREATE DATABASE IF NOT EXISTS flowkit_camunda DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci;
CREATE DATABASE IF NOT EXISTS flowkit_flowable DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci;
CREATE DATABASE IF NOT EXISTS flowkit_admin DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci;
CREATE DATABASE IF NOT EXISTS flowkit_example DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci;
CREATE DATABASE IF NOT EXISTS flowkit_oa_mock DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci;
