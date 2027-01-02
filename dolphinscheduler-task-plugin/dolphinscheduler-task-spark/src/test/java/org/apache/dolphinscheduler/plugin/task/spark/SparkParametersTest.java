/*
 * Licensed to the Apache Software Foundation (ASF) under one or more
 * contributor license agreements.  See the NOTICE file distributed with
 * this work for additional information regarding copyright ownership.
 * The ASF licenses this file to You under the Apache License, Version 2.0
 * (the "License"); you may not use this file except in compliance with
 * the License.  You may obtain a copy of the License at
 *
 *    http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.apache.dolphinscheduler.plugin.task.spark;

import org.apache.dolphinscheduler.plugin.task.api.model.ResourceInfo;

import java.util.Arrays;
import java.util.LinkedList;
import java.util.List;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

public class SparkParametersTest {

    @Test
    public void getResourceFilesList() {
        SparkParameters sparkParameters = new SparkParameters();
        Assertions.assertTrue(sparkParameters.getResourceFilesList().isEmpty());

        ResourceInfo mainResource = new ResourceInfo();
        mainResource.setResourceName("testSparkMain-1.0.0-SNAPSHOT.jar\"");
        sparkParameters.setMainJar(mainResource);

        LinkedList<ResourceInfo> resourceInfos = new LinkedList<>();
        ResourceInfo resourceInfo1 = new ResourceInfo();
        resourceInfo1.setResourceName("testSparkParameters1.jar");
        resourceInfos.add(resourceInfo1);

        sparkParameters.setResourceList(resourceInfos);
        List<ResourceInfo> resourceFilesList = sparkParameters.getResourceFilesList();
        Assertions.assertNotNull(resourceFilesList);
        Assertions.assertEquals(2, resourceFilesList.size());

        ResourceInfo resourceInfo2 = new ResourceInfo();
        resourceInfo2.setResourceName("testSparkParameters2.jar");
        resourceInfos.add(resourceInfo2);

        sparkParameters.setResourceList(resourceInfos);
        resourceFilesList = sparkParameters.getResourceFilesList();
        Assertions.assertNotNull(resourceFilesList);
        Assertions.assertEquals(3, resourceFilesList.size());
    }

    @Test
    public void getResourceFilesListWithNewSparkSubmitOptions() {
        SparkParameters sparkParameters = new SparkParameters();

        ResourceInfo mainJar = new ResourceInfo();
        mainJar.setResourceName("main.py");
        sparkParameters.setMainJar(mainJar);

        ResourceInfo pyFile1 = new ResourceInfo();
        pyFile1.setResourceName("a.py");
        ResourceInfo pyFile2 = new ResourceInfo();
        pyFile2.setResourceName("b.zip");
        sparkParameters.setPyFiles(Arrays.asList(pyFile1, pyFile2));

        ResourceInfo archive = new ResourceInfo();
        archive.setResourceName("c.tar.gz");
        sparkParameters.setArchives(Arrays.asList(archive));

        ResourceInfo keytab = new ResourceInfo();
        keytab.setResourceName("user.keytab");
        sparkParameters.setKeytab(keytab);

        List<ResourceInfo> resourceFilesList = sparkParameters.getResourceFilesList();
        Assertions.assertEquals(5, resourceFilesList.size());
        Assertions.assertTrue(resourceFilesList.contains(mainJar));
        Assertions.assertTrue(resourceFilesList.contains(pyFile1));
        Assertions.assertTrue(resourceFilesList.contains(pyFile2));
        Assertions.assertTrue(resourceFilesList.contains(archive));
        Assertions.assertTrue(resourceFilesList.contains(keytab));
    }

    @Test
    public void testCheckParametersPrincipalWithoutKeytab() {
        SparkParameters sparkParameters = new SparkParameters();
        sparkParameters.setProgramType(ProgramType.JAVA);
        ResourceInfo mainJar = new ResourceInfo();
        mainJar.setResourceName("test.jar");
        sparkParameters.setMainJar(mainJar);
        sparkParameters.setPrincipal("user@REALM");
        Assertions.assertFalse(sparkParameters.checkParameters());
    }

    @Test
    public void testCheckParametersKeytabWithoutPrincipal() {
        SparkParameters sparkParameters = new SparkParameters();
        sparkParameters.setProgramType(ProgramType.JAVA);
        ResourceInfo mainJar = new ResourceInfo();
        mainJar.setResourceName("test.jar");
        sparkParameters.setMainJar(mainJar);
        ResourceInfo keytab = new ResourceInfo();
        keytab.setResourceName("user.keytab");
        sparkParameters.setKeytab(keytab);
        Assertions.assertFalse(sparkParameters.checkParameters());
    }

    @Test
    public void testCheckParametersPrincipalAndKeytab() {
        SparkParameters sparkParameters = new SparkParameters();
        sparkParameters.setProgramType(ProgramType.JAVA);
        ResourceInfo mainJar = new ResourceInfo();
        mainJar.setResourceName("test.jar");
        sparkParameters.setMainJar(mainJar);
        sparkParameters.setPrincipal("user@REALM");
        ResourceInfo keytab = new ResourceInfo();
        keytab.setResourceName("user.keytab");
        sparkParameters.setKeytab(keytab);
        Assertions.assertTrue(sparkParameters.checkParameters());
    }

    @Test
    public void testCheckParametersBlankPrincipalWithoutKeytab() {
        SparkParameters sparkParameters = new SparkParameters();
        sparkParameters.setProgramType(ProgramType.JAVA);
        ResourceInfo mainJar = new ResourceInfo();
        mainJar.setResourceName("test.jar");
        sparkParameters.setMainJar(mainJar);
        sparkParameters.setPrincipal("   ");
        Assertions.assertTrue(sparkParameters.checkParameters());
    }

    @Test
    public void testCheckParametersBlankPrincipalWithKeytab() {
        SparkParameters sparkParameters = new SparkParameters();
        sparkParameters.setProgramType(ProgramType.JAVA);
        ResourceInfo mainJar = new ResourceInfo();
        mainJar.setResourceName("test.jar");
        sparkParameters.setMainJar(mainJar);
        sparkParameters.setPrincipal("   ");
        ResourceInfo keytab = new ResourceInfo();
        keytab.setResourceName("user.keytab");
        sparkParameters.setKeytab(keytab);
        Assertions.assertFalse(sparkParameters.checkParameters());
    }

    @Test
    public void testCheckParametersCommaInPyFiles() {
        SparkParameters sparkParameters = new SparkParameters();
        sparkParameters.setProgramType(ProgramType.JAVA);
        ResourceInfo mainJar = new ResourceInfo();
        mainJar.setResourceName("test.jar");
        sparkParameters.setMainJar(mainJar);
        ResourceInfo pyFile = new ResourceInfo();
        pyFile.setResourceName("/dir/config,prod.zip");
        sparkParameters.setPyFiles(Arrays.asList(pyFile));
        Assertions.assertFalse(sparkParameters.checkParameters());
    }

    @Test
    public void testCheckParametersCommaInArchives() {
        SparkParameters sparkParameters = new SparkParameters();
        sparkParameters.setProgramType(ProgramType.JAVA);
        ResourceInfo mainJar = new ResourceInfo();
        mainJar.setResourceName("test.jar");
        sparkParameters.setMainJar(mainJar);
        ResourceInfo archive = new ResourceInfo();
        archive.setResourceName("/dir/config,prod.tar.gz");
        sparkParameters.setArchives(Arrays.asList(archive));
        Assertions.assertFalse(sparkParameters.checkParameters());
    }

    @Test
    public void testCheckParametersNullEntryInPyFiles() {
        SparkParameters sparkParameters = new SparkParameters();
        sparkParameters.setProgramType(ProgramType.JAVA);
        ResourceInfo mainJar = new ResourceInfo();
        mainJar.setResourceName("test.jar");
        sparkParameters.setMainJar(mainJar);
        sparkParameters.setPyFiles(Arrays.asList((ResourceInfo) null));
        Assertions.assertFalse(sparkParameters.checkParameters());
    }

    @Test
    public void testCheckParametersEmptyArchiveEntry() {
        SparkParameters sparkParameters = new SparkParameters();
        sparkParameters.setProgramType(ProgramType.JAVA);
        ResourceInfo mainJar = new ResourceInfo();
        mainJar.setResourceName("test.jar");
        sparkParameters.setMainJar(mainJar);
        sparkParameters.setArchives(Arrays.asList(new ResourceInfo()));
        Assertions.assertFalse(sparkParameters.checkParameters());
    }

    @Test
    public void testCheckParametersEmptyKeytabWithoutPrincipal() {
        SparkParameters sparkParameters = new SparkParameters();
        sparkParameters.setProgramType(ProgramType.JAVA);
        ResourceInfo mainJar = new ResourceInfo();
        mainJar.setResourceName("test.jar");
        sparkParameters.setMainJar(mainJar);
        sparkParameters.setKeytab(new ResourceInfo());
        Assertions.assertFalse(sparkParameters.checkParameters());
    }

    @Test
    public void testCheckParametersEmptyKeytabWithPrincipal() {
        SparkParameters sparkParameters = new SparkParameters();
        sparkParameters.setProgramType(ProgramType.JAVA);
        ResourceInfo mainJar = new ResourceInfo();
        mainJar.setResourceName("test.jar");
        sparkParameters.setMainJar(mainJar);
        sparkParameters.setPrincipal("user@REALM");
        sparkParameters.setKeytab(new ResourceInfo());
        Assertions.assertFalse(sparkParameters.checkParameters());
    }

    @Test
    public void testCheckParametersOptionalFieldsOmitted() {
        SparkParameters sparkParameters = new SparkParameters();
        sparkParameters.setProgramType(ProgramType.JAVA);
        ResourceInfo mainJar = new ResourceInfo();
        mainJar.setResourceName("test.jar");
        sparkParameters.setMainJar(mainJar);
        Assertions.assertTrue(sparkParameters.checkParameters());
    }

    @Test
    public void testCheckParametersDuplicateBasenameInPyFiles() {
        SparkParameters sparkParameters = new SparkParameters();
        sparkParameters.setProgramType(ProgramType.PYTHON);
        ResourceInfo mainJar = new ResourceInfo();
        mainJar.setResourceName("main.py");
        sparkParameters.setMainJar(mainJar);
        ResourceInfo pyFile1 = new ResourceInfo();
        pyFile1.setResourceName("/dev/config.zip");
        ResourceInfo pyFile2 = new ResourceInfo();
        pyFile2.setResourceName("/prod/config.zip");
        sparkParameters.setPyFiles(Arrays.asList(pyFile1, pyFile2));
        Assertions.assertFalse(sparkParameters.checkParameters());
    }

    @Test
    public void testCheckParametersDuplicateBasenameInArchives() {
        SparkParameters sparkParameters = new SparkParameters();
        sparkParameters.setProgramType(ProgramType.JAVA);
        ResourceInfo mainJar = new ResourceInfo();
        mainJar.setResourceName("test.jar");
        sparkParameters.setMainJar(mainJar);
        ResourceInfo archive1 = new ResourceInfo();
        archive1.setResourceName("/dev/config.zip");
        ResourceInfo archive2 = new ResourceInfo();
        archive2.setResourceName("/prod/config.zip");
        sparkParameters.setArchives(Arrays.asList(archive1, archive2));
        Assertions.assertFalse(sparkParameters.checkParameters());
    }

    @Test
    public void testCheckParametersDuplicateBasenameAcrossPyFilesAndArchives() {
        SparkParameters sparkParameters = new SparkParameters();
        sparkParameters.setProgramType(ProgramType.PYTHON);
        ResourceInfo mainJar = new ResourceInfo();
        mainJar.setResourceName("main.py");
        sparkParameters.setMainJar(mainJar);
        ResourceInfo pyFile = new ResourceInfo();
        pyFile.setResourceName("/dev/config.zip");
        sparkParameters.setPyFiles(Arrays.asList(pyFile));
        ResourceInfo archive = new ResourceInfo();
        archive.setResourceName("/prod/config.zip");
        sparkParameters.setArchives(Arrays.asList(archive));
        Assertions.assertFalse(sparkParameters.checkParameters());
    }

    @Test
    public void testCheckParametersDistinctBasenamesValid() {
        SparkParameters sparkParameters = new SparkParameters();
        sparkParameters.setProgramType(ProgramType.PYTHON);
        ResourceInfo mainJar = new ResourceInfo();
        mainJar.setResourceName("main.py");
        sparkParameters.setMainJar(mainJar);
        ResourceInfo pyFile1 = new ResourceInfo();
        pyFile1.setResourceName("/a/dep.py");
        ResourceInfo pyFile2 = new ResourceInfo();
        pyFile2.setResourceName("/b/deps.zip");
        sparkParameters.setPyFiles(Arrays.asList(pyFile1, pyFile2));
        ResourceInfo archive = new ResourceInfo();
        archive.setResourceName("/c/d.tar.gz");
        sparkParameters.setArchives(Arrays.asList(archive));
        Assertions.assertTrue(sparkParameters.checkParameters());
    }

    @Test
    public void testCheckParametersHashInKeytab() {
        SparkParameters sparkParameters = new SparkParameters();
        sparkParameters.setProgramType(ProgramType.JAVA);
        ResourceInfo mainJar = new ResourceInfo();
        mainJar.setResourceName("test.jar");
        sparkParameters.setMainJar(mainJar);
        sparkParameters.setPrincipal("user@REALM");
        ResourceInfo keytab = new ResourceInfo();
        keytab.setResourceName("/kerberos/service#prod.keytab");
        sparkParameters.setKeytab(keytab);
        Assertions.assertFalse(sparkParameters.checkParameters());
    }

    @Test
    public void testCheckParametersGlobInPyFiles() {
        SparkParameters sparkParameters = new SparkParameters();
        sparkParameters.setProgramType(ProgramType.PYTHON);
        ResourceInfo mainJar = new ResourceInfo();
        mainJar.setResourceName("main.py");
        sparkParameters.setMainJar(mainJar);
        ResourceInfo pyFile = new ResourceInfo();
        pyFile.setResourceName("/dir/deps[3].zip");
        sparkParameters.setPyFiles(Arrays.asList(pyFile));
        Assertions.assertFalse(sparkParameters.checkParameters());
    }

    @Test
    public void testCheckParametersGlobInArchives() {
        SparkParameters sparkParameters = new SparkParameters();
        sparkParameters.setProgramType(ProgramType.JAVA);
        ResourceInfo mainJar = new ResourceInfo();
        mainJar.setResourceName("test.jar");
        sparkParameters.setMainJar(mainJar);
        ResourceInfo archive = new ResourceInfo();
        archive.setResourceName("/dir/deps*.tar.gz");
        sparkParameters.setArchives(Arrays.asList(archive));
        Assertions.assertFalse(sparkParameters.checkParameters());
    }

    @Test
    public void testCheckParametersMainScriptBasenameCollidesWithPyFile() {
        SparkParameters sparkParameters = new SparkParameters();
        sparkParameters.setProgramType(ProgramType.PYTHON);
        ResourceInfo mainJar = new ResourceInfo();
        mainJar.setResourceName("/jobs/normalize.py");
        sparkParameters.setMainJar(mainJar);
        ResourceInfo pyFile = new ResourceInfo();
        pyFile.setResourceName("/shared/normalize.py");
        sparkParameters.setPyFiles(Arrays.asList(pyFile));
        Assertions.assertFalse(sparkParameters.checkParameters());
    }

    @Test
    public void testCheckParametersJavaMainJarBasenameDoesNotCollide() {
        SparkParameters sparkParameters = new SparkParameters();
        sparkParameters.setProgramType(ProgramType.JAVA);
        ResourceInfo mainJar = new ResourceInfo();
        mainJar.setResourceName("/jobs/normalize.jar");
        sparkParameters.setMainJar(mainJar);
        ResourceInfo archive = new ResourceInfo();
        archive.setResourceName("/shared/normalize.jar");
        sparkParameters.setArchives(Arrays.asList(archive));
        Assertions.assertTrue(sparkParameters.checkParameters());
    }

    @Test
    public void testCheckParametersPyFilesFlagInOthersWithFieldSet() {
        SparkParameters sparkParameters = new SparkParameters();
        sparkParameters.setProgramType(ProgramType.PYTHON);
        ResourceInfo mainJar = new ResourceInfo();
        mainJar.setResourceName("main.py");
        sparkParameters.setMainJar(mainJar);
        ResourceInfo pyFile = new ResourceInfo();
        pyFile.setResourceName("/a/dep.py");
        sparkParameters.setPyFiles(Arrays.asList(pyFile));
        sparkParameters.setOthers("--py-files /legacy/deps.zip");
        Assertions.assertFalse(sparkParameters.checkParameters());
    }

    @Test
    public void testCheckParametersArchivesFlagInOthersWithFieldSet() {
        SparkParameters sparkParameters = new SparkParameters();
        sparkParameters.setProgramType(ProgramType.JAVA);
        ResourceInfo mainJar = new ResourceInfo();
        mainJar.setResourceName("test.jar");
        sparkParameters.setMainJar(mainJar);
        ResourceInfo archive = new ResourceInfo();
        archive.setResourceName("/a/env.zip");
        sparkParameters.setArchives(Arrays.asList(archive));
        sparkParameters.setOthers("--archives /legacy/old.zip#env");
        Assertions.assertFalse(sparkParameters.checkParameters());
    }

    @Test
    public void testCheckParametersPrincipalFlagInOthersWithFieldSet() {
        SparkParameters sparkParameters = new SparkParameters();
        sparkParameters.setProgramType(ProgramType.JAVA);
        ResourceInfo mainJar = new ResourceInfo();
        mainJar.setResourceName("test.jar");
        sparkParameters.setMainJar(mainJar);
        sparkParameters.setPrincipal("user@REALM");
        ResourceInfo keytab = new ResourceInfo();
        keytab.setResourceName("user.keytab");
        sparkParameters.setKeytab(keytab);
        sparkParameters.setOthers("--principal legacy@REALM");
        Assertions.assertFalse(sparkParameters.checkParameters());
    }

    @Test
    public void testCheckParametersKeytabFlagInOthersWithFieldSet() {
        SparkParameters sparkParameters = new SparkParameters();
        sparkParameters.setProgramType(ProgramType.JAVA);
        ResourceInfo mainJar = new ResourceInfo();
        mainJar.setResourceName("test.jar");
        sparkParameters.setMainJar(mainJar);
        sparkParameters.setPrincipal("user@REALM");
        ResourceInfo keytab = new ResourceInfo();
        keytab.setResourceName("user.keytab");
        sparkParameters.setKeytab(keytab);
        sparkParameters.setOthers("--keytab /legacy/user.keytab");
        Assertions.assertFalse(sparkParameters.checkParameters());
    }

    @Test
    public void testCheckParametersFlagInOthersEqualsFormWithFieldSet() {
        SparkParameters sparkParameters = new SparkParameters();
        sparkParameters.setProgramType(ProgramType.PYTHON);
        ResourceInfo mainJar = new ResourceInfo();
        mainJar.setResourceName("main.py");
        sparkParameters.setMainJar(mainJar);
        ResourceInfo pyFile = new ResourceInfo();
        pyFile.setResourceName("/a/dep.py");
        sparkParameters.setPyFiles(Arrays.asList(pyFile));
        sparkParameters.setOthers("--py-files=/legacy/deps.zip");
        Assertions.assertFalse(sparkParameters.checkParameters());
    }

    @Test
    public void testCheckParametersFlagInOthersWithoutFieldsIsValid() {
        SparkParameters sparkParameters = new SparkParameters();
        sparkParameters.setProgramType(ProgramType.JAVA);
        ResourceInfo mainJar = new ResourceInfo();
        mainJar.setResourceName("test.jar");
        sparkParameters.setMainJar(mainJar);
        sparkParameters.setOthers(
                "--py-files /legacy/deps.zip --archives /legacy/old.zip#env --principal legacy@REALM --keytab /legacy/user.keytab");
        Assertions.assertTrue(sparkParameters.checkParameters());
    }

    @Test
    public void testCheckParametersQuotedArchivesFlagInOthersWithFieldSet() {
        // the shell strips the quotes, so the quoted flag still overrides the dedicated field
        SparkParameters sparkParameters = new SparkParameters();
        sparkParameters.setProgramType(ProgramType.JAVA);
        ResourceInfo mainJar = new ResourceInfo();
        mainJar.setResourceName("test.jar");
        sparkParameters.setMainJar(mainJar);
        ResourceInfo archive = new ResourceInfo();
        archive.setResourceName("/a/env.zip");
        sparkParameters.setArchives(Arrays.asList(archive));
        sparkParameters.setOthers("\"--archives\" old.zip#env");
        Assertions.assertFalse(sparkParameters.checkParameters());
    }

    @Test
    public void testCheckParametersQuotedPyFilesFlagInOthersWithFieldSet() {
        SparkParameters sparkParameters = new SparkParameters();
        sparkParameters.setProgramType(ProgramType.PYTHON);
        ResourceInfo mainJar = new ResourceInfo();
        mainJar.setResourceName("main.py");
        sparkParameters.setMainJar(mainJar);
        ResourceInfo pyFile = new ResourceInfo();
        pyFile.setResourceName("/a/dep.py");
        sparkParameters.setPyFiles(Arrays.asList(pyFile));
        sparkParameters.setOthers("'--py-files' /legacy/deps.zip");
        Assertions.assertFalse(sparkParameters.checkParameters());
    }

    @Test
    public void testCheckParametersFlagLikeTextInQuotedValueIsValid() {
        // flag-like text inside a quoted configuration value is not a flag
        SparkParameters sparkParameters = new SparkParameters();
        sparkParameters.setProgramType(ProgramType.JAVA);
        ResourceInfo mainJar = new ResourceInfo();
        mainJar.setResourceName("test.jar");
        sparkParameters.setMainJar(mainJar);
        ResourceInfo archive = new ResourceInfo();
        archive.setResourceName("/a/env.zip");
        sparkParameters.setArchives(Arrays.asList(archive));
        sparkParameters.setOthers("--conf \"key --archives value\"");
        Assertions.assertTrue(sparkParameters.checkParameters());
    }

    @Test
    public void testCheckParametersFilesInOthersCollidingWithArchives() {
        // Spark stages the --files entries first, under their file name
        SparkParameters sparkParameters = new SparkParameters();
        sparkParameters.setProgramType(ProgramType.JAVA);
        ResourceInfo mainJar = new ResourceInfo();
        mainJar.setResourceName("test.jar");
        sparkParameters.setMainJar(mainJar);
        ResourceInfo archive = new ResourceInfo();
        archive.setResourceName("/prod/config.zip");
        sparkParameters.setArchives(Arrays.asList(archive));
        sparkParameters.setOthers("--files hdfs:///shared/config.zip");
        Assertions.assertFalse(sparkParameters.checkParameters());
    }

    @Test
    public void testCheckParametersFilesInOthersCollidingWithPyFiles() {
        SparkParameters sparkParameters = new SparkParameters();
        sparkParameters.setProgramType(ProgramType.PYTHON);
        ResourceInfo mainJar = new ResourceInfo();
        mainJar.setResourceName("main.py");
        sparkParameters.setMainJar(mainJar);
        ResourceInfo pyFile = new ResourceInfo();
        pyFile.setResourceName("/shared/normalize.py");
        sparkParameters.setPyFiles(Arrays.asList(pyFile));
        sparkParameters.setOthers("--files hdfs:///jobs/normalize.py");
        Assertions.assertFalse(sparkParameters.checkParameters());
    }

    @Test
    public void testCheckParametersFilesLinkNameInOthersCollidingWithArchives() {
        // a '#link' entry stages under its link name
        SparkParameters sparkParameters = new SparkParameters();
        sparkParameters.setProgramType(ProgramType.JAVA);
        ResourceInfo mainJar = new ResourceInfo();
        mainJar.setResourceName("test.jar");
        sparkParameters.setMainJar(mainJar);
        ResourceInfo archive = new ResourceInfo();
        archive.setResourceName("/prod/dependencies.zip");
        sparkParameters.setArchives(Arrays.asList(archive));
        sparkParameters.setOthers("--files hdfs:///shared/libs.zip#dependencies.zip");
        Assertions.assertFalse(sparkParameters.checkParameters());
    }

    @Test
    public void testCheckParametersFilesInOthersEqualsFormCollidingWithArchives() {
        SparkParameters sparkParameters = new SparkParameters();
        sparkParameters.setProgramType(ProgramType.JAVA);
        ResourceInfo mainJar = new ResourceInfo();
        mainJar.setResourceName("test.jar");
        sparkParameters.setMainJar(mainJar);
        ResourceInfo archive = new ResourceInfo();
        archive.setResourceName("/prod/config.zip");
        sparkParameters.setArchives(Arrays.asList(archive));
        sparkParameters.setOthers("--verbose --files=hdfs:///shared/config.zip");
        Assertions.assertFalse(sparkParameters.checkParameters());
    }

    @Test
    public void testCheckParametersFilesInOthersWithoutCollisionIsValid() {
        SparkParameters sparkParameters = new SparkParameters();
        sparkParameters.setProgramType(ProgramType.JAVA);
        ResourceInfo mainJar = new ResourceInfo();
        mainJar.setResourceName("test.jar");
        sparkParameters.setMainJar(mainJar);
        ResourceInfo archive = new ResourceInfo();
        archive.setResourceName("/prod/config.zip");
        sparkParameters.setArchives(Arrays.asList(archive));
        sparkParameters.setOthers("--files hdfs:///shared/data.zip");
        Assertions.assertTrue(sparkParameters.checkParameters());
    }

    @Test
    public void testCheckParametersDuplicateFilesEntriesInOthers() {
        // duplicate staging names within Option Parameters abort the YARN staging as well
        SparkParameters sparkParameters = new SparkParameters();
        sparkParameters.setProgramType(ProgramType.JAVA);
        ResourceInfo mainJar = new ResourceInfo();
        mainJar.setResourceName("test.jar");
        sparkParameters.setMainJar(mainJar);
        sparkParameters.setOthers("--files hdfs:///a/config.zip --files hdfs:///b/config.zip");
        Assertions.assertFalse(sparkParameters.checkParameters());
    }
}
